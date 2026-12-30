package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.dto.WipFlowRequest;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.BaseDefect;
import com.qtech.mes.entity.BaseProcess;
import com.qtech.mes.entity.ProdReport;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.BaseDefectMapper;
import com.qtech.mes.mapper.ProdReportMapper;
import com.qtech.mes.mapper.ProdWipLogMapper;
import com.qtech.mes.mapper.ProdWipMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.mapper.QcDefectMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在制品（WIP）流转服务 —— 全系统最核心的逻辑。
 *
 * 三条硬规则：
 * 1) 不能跳工序：产品当前工序必须等于扫码工序；
 * 2) 不能重复过站：同一 SN 同一工序只允许一条 PASS 记录（数据库唯一键兜底）；
 * 3) 不良品必须先由 QC 判定，返修放行后才允许重投。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WipService {

    private final ProdWipMapper wipMapper;
    private final ProdWipLogMapper wipLogMapper;
    private final ProdWorkOrderMapper workOrderMapper;
    private final ProdReportMapper reportMapper;
    private final BaseDeviceMapper deviceMapper;
    private final BaseDefectMapper defectTypeMapper;
    private final QcDefectMapper defectMapper;
    private final RouteService routeService;
    private final AlarmService alarmService;

    // ------------------------------------------------------------ 建码/查询 --

    /** 开工建码：为工单批量生成产品二维码（SN） */
    @Transactional
    public List<ProdWip> createBatch(String woNo, int qty) {
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, woNo));
        if (wo == null) {
            throw new BizException(404, "工单不存在: " + woNo);
        }
        List<BaseProcess> route = routeService.routeOf(wo.getProductCode());
        if (route.isEmpty()) {
            throw new BizException("该产品未配置工艺路线，无法建码");
        }
        Long exist = wipMapper.selectCount(new LambdaQueryWrapper<ProdWip>()
                .eq(ProdWip::getWoNo, woNo));
        int start = (exist == null ? 0 : exist.intValue()) + 1;

        List<ProdWip> created = new ArrayList<>();
        for (int i = 0; i < qty; i++) {
            String sn = woNo + "-" + String.format("%05d", start + i);
            ProdWip wip = new ProdWip();
            wip.setSn(sn);
            wip.setWoNo(woNo);
            wip.setProductCode(wo.getProductCode());
            wip.setCurrentProcessCode(route.get(0).getProcessCode());
            wip.setCurrentSeqNo(0);
            wip.setFinishStep(0);
            wip.setTotalStep(route.size());
            wip.setStatus(MesConst.Wip.WAITING);
            wip.setLineCode(wo.getLineCode());
            wip.setHoldFlag(0);
            wip.setVersion(0);
            wip.setCreateTime(LocalDateTime.now());
            wip.setUpdateTime(LocalDateTime.now());
            wipMapper.insert(wip);
            created.add(wip);
        }
        return created;
    }

    public Page<ProdWip> page(long pageNum, long pageSize, String status, String keyword) {
        Page<ProdWip> page = wipMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProdWip>()
                        .eq(status != null && !status.isBlank(), ProdWip::getStatus, status)
                        .and(keyword != null && !keyword.isBlank(), w -> w
                                .like(ProdWip::getSn, keyword)
                                .or().like(ProdWip::getWoNo, keyword))
                        .orderByDesc(ProdWip::getUpdateTime));
        page.getRecords().forEach(this::fillNames);
        return page;
    }

    private void fillNames(ProdWip wip) {
        BaseProcess p = routeService.getProcess(wip.getCurrentProcessCode());
        wip.setCurrentProcessName(p == null ? null : p.getProcessName());
    }

    public ProdWip bySn(String sn) {
        ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>().eq(ProdWip::getSn, sn));
        if (wip == null) {
            throw new BizException(404, "未找到产品二维码: " + sn);
        }
        fillNames(wip);
        return wip;
    }

    public List<ProdWipLog> logsOf(String sn) {
        List<ProdWipLog> logs = wipLogMapper.selectList(new LambdaQueryWrapper<ProdWipLog>()
                .eq(ProdWipLog::getSn, sn)
                .orderByAsc(ProdWipLog::getSeqNo));
        logs.forEach(l -> {
            if (l.getDeviceCode() != null) {
                BaseDevice d = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                        .eq(BaseDevice::getDeviceCode, l.getDeviceCode()));
                l.setDeviceName(d == null ? l.getDeviceCode() : d.getDeviceName());
            }
        });
        return logs;
    }

    // -------------------------------------------------------------- 过站核心 --

    @Transactional
    public Map<String, Object> flow(WipFlowRequest req) {
        if (req.getSn() == null || req.getSn().isBlank()) {
            throw new BizException(400, "请先扫描产品二维码");
        }
        String sn = req.getSn().trim();

        ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>().eq(ProdWip::getSn, sn));
        if (wip == null) {
            throw new BizException("未找到产品二维码 " + sn + "，请确认工单是否已开工建码");
        }
        if (MesConst.Wip.SCRAP.equals(wip.getStatus())) {
            throw new BizException("该产品已判定报废，禁止继续流转");
        }
        if (MesConst.Wip.FINISHED.equals(wip.getStatus())) {
            throw new BizException("该产品已完工入库，禁止重复过站");
        }
        if (wip.getHoldFlag() != null && wip.getHoldFlag() == 1) {
            throw new BizException("该产品已被挂起，需班组长解挂后才能流转");
        }

        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, wip.getWoNo()));
        if (wo == null) {
            throw new BizException("产品关联的工单不存在");
        }
        if (!MesConst.Wo.RUNNING.equals(wo.getStatus())) {
            throw new BizException("工单[" + wo.getWoNo() + "]当前状态为 " + wo.getStatus() + "，禁止过站");
        }

        BaseProcess process = routeService.getProcess(req.getProcessCode());
        if (process == null) {
            throw new BizException("工序不存在: " + req.getProcessCode());
        }
        int seq = routeService.indexOf(wip.getProductCode(), process.getProcessCode());
        if (seq < 0) {
            throw new BizException("工序[" + process.getProcessName() + "]不在该产品的工艺路线内");
        }

        // ---- 防重复过站 ----
        ProdWipLog existLog = wipLogMapper.selectOne(new LambdaQueryWrapper<ProdWipLog>()
                .eq(ProdWipLog::getSn, sn)
                .eq(ProdWipLog::getProcessCode, process.getProcessCode()));
        boolean repairRetest = false;
        if (existLog != null) {
            if (MesConst.Result.PASS.equals(existLog.getResult())) {
                throw new BizException("重复过站拦截：该产品已经在[" + process.getProcessName() + "]过站完成");
            }
            if (!MesConst.Wip.REPAIR.equals(wip.getStatus())) {
                throw new BizException("该产品在[" + process.getProcessName()
                        + "]判为不良，需 QC 判定返修并放行后才能重投");
            }
            repairRetest = true;
        }

        // ---- 防跳工序 ----
        if (!process.getProcessCode().equals(wip.getCurrentProcessCode())) {
            BaseProcess current = routeService.getProcess(wip.getCurrentProcessCode());
            throw new BizException("跳工序拦截：该产品当前应经过[" + (current == null ? "-" : current.getProcessName())
                    + "]，不能直接做[" + process.getProcessName() + "]");
        }
        if (wip.getFinishStep() != null && wip.getFinishStep() != seq) {
            throw new BizException("工序顺序异常：该产品已完成 " + wip.getFinishStep() + " 道工序，当前工序序号应为 "
                    + (wip.getFinishStep() + 1));
        }

        String warning = checkTimeLimit(sn, seq);
        LocalDateTime now = LocalDateTime.now();
        boolean pass = !MesConst.Result.FAIL.equalsIgnoreCase(req.getResult());
        String result = pass ? MesConst.Result.PASS : MesConst.Result.FAIL;

        LocalDateTime inTime = existLog != null ? existLog.getInTime() : null;
        if (inTime == null) {
            inTime = wip.getUpdateTime() == null ? wip.getCreateTime() : wip.getUpdateTime();
        }

        ProdWipLog logRow;
        if (repairRetest) {
            logRow = existLog;
            logRow.setResult(result);
            logRow.setOutTime(now);
            logRow.setOperator(UserContext.operator());
            logRow.setDeviceCode(req.getDeviceCode());
            logRow.setRemark("返修后复测" + (req.getRemark() == null ? "" : "：" + req.getRemark()));
        } else {
            logRow = new ProdWipLog();
            logRow.setSn(sn);
            logRow.setWoNo(wip.getWoNo());
            logRow.setProcessCode(process.getProcessCode());
            logRow.setProcessName(process.getProcessName());
            logRow.setSeqNo(seq);
            logRow.setResult(result);
            logRow.setDeviceCode(req.getDeviceCode());
            logRow.setOperator(UserContext.operator());
            logRow.setInTime(inTime);
            logRow.setOutTime(now);
            logRow.setRemark(req.getRemark());
        }
        logRow.setDurationSec((int) Duration.between(inTime, now).getSeconds());
        if (repairRetest) {
            wipLogMapper.updateById(logRow);
        } else {
            try {
                wipLogMapper.insert(logRow);
            } catch (DuplicateKeyException e) {
                // 两个工位同时扫同一个 SN 的同一道工序时，数据库唯一键
                // uk_wip_log_sn_process 会兜住后写入的那一条。这里把它翻译成
                // 可读的业务提示，避免把数据库约束错误直接抛给车间界面。
                throw new BizException("该产品正被其他工位操作（并发冲突），请刷新后重试");
            }
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("sn", sn);
        resp.put("processCode", process.getProcessCode());
        resp.put("processName", process.getProcessName());
        resp.put("result", result);
        resp.put("operator", UserContext.operator());
        resp.put("deviceCode", req.getDeviceCode());
        resp.put("outTime", now);
        if (warning != null) {
            resp.put("warning", warning);
        }

        if (!pass) {
            wip.setStatus(MesConst.Wip.DEFECT);
            wip.setUpdateTime(now);
            wipMapper.updateById(wip);
            wo.setDefectQty((wo.getDefectQty() == null ? 0 : wo.getDefectQty()) + 1);
            wo.setUpdateTime(now);
            workOrderMapper.updateById(wo);
            saveReport(wip, process, 0, 1, 0);
            // 自动生成不良单，进入 QC 处置闭环（返修 / 报废 / 让步接收）
            QcDefect defect = new QcDefect();
            defect.setDefectNo("DF" + now.format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")));
            defect.setWoNo(wip.getWoNo());
            defect.setSn(sn);
            defect.setProductCode(wip.getProductCode());
            defect.setProcessCode(process.getProcessCode());
            defect.setDeviceCode(req.getDeviceCode());
            defect.setDefectCode(req.getDefectCode());
            BaseDefect defectType = req.getDefectCode() == null ? null
                    : defectTypeMapper.selectOne(new LambdaQueryWrapper<BaseDefect>()
                            .eq(BaseDefect::getDefectCode, req.getDefectCode()));
            defect.setDefectName(defectType != null ? defectType.getDefectName()
                    : (req.getRemark() == null || req.getRemark().isBlank() ? "工序判定不良" : req.getRemark()));
            defect.setDefectQty(1);
            defect.setDefectDesc(req.getRemark() == null ? defect.getDefectName() : req.getRemark());
            defect.setDiscoverer(UserContext.operator());
            defect.setDiscoverTime(now);
            defect.setHandleStatus(MesConst.Defect.OPEN);
            defectMapper.insert(defect);
            alarmService.raise(MesConst.Alarm.TYPE_DEFECT_RATE, MesConst.Alarm.LEVEL_MIDDLE,
                    "工序不良：" + process.getProcessName(), "SN " + sn + " 在[" + process.getProcessName()
                            + "]判为不良，等待 QC 处理", "WIP", sn, MesConst.Role.QC);
            resp.put("defectNo", defect.getDefectNo());
            resp.put("finished", false);
            resp.put("status", MesConst.Wip.DEFECT);
            resp.put("message", "已记录不良并生成不良单 " + defect.getDefectNo() + "，请 QC 判定返修或报废");
            return resp;
        }

        BaseProcess next = routeService.nextOf(wip.getProductCode(), process.getProcessCode());
        wip.setFinishStep(seq + 1);
        wip.setUpdateTime(now);
        if (next == null) {
            wip.setStatus(MesConst.Wip.FINISHED);
            // 注意：MyBatis-Plus 的 updateById 默认忽略 null 字段，
            // 因此这里保留最后一道工序作为"当前工序"，仅把状态置为已完工。
            resp.put("finished", true);
            resp.put("status", MesConst.Wip.FINISHED);
            resp.put("message", "全部工序完成，产品已完工入库");
            wo.setDoneQty((wo.getDoneQty() == null ? 0 : wo.getDoneQty()) + 1);
            wo.setGoodQty((wo.getGoodQty() == null ? 0 : wo.getGoodQty()) + 1);
            saveReport(wip, process, 1, 0, 0);
        } else {
            wip.setStatus(MesConst.Wip.WAITING);
            wip.setCurrentProcessCode(next.getProcessCode());
            wip.setCurrentSeqNo(routeService.indexOf(wip.getProductCode(), next.getProcessCode()));
            BaseProcess after = routeService.nextOf(wip.getProductCode(), next.getProcessCode());
            wip.setNextProcessCode(after == null ? null : after.getProcessCode());
            resp.put("finished", false);
            resp.put("status", MesConst.Wip.WAITING);
            resp.put("nextProcessCode", next.getProcessCode());
            resp.put("nextProcessName", next.getProcessName());
            resp.put("message", "过站成功，下一道工序：" + next.getProcessName());
        }

        int updated = wipMapper.updateById(wip);
        if (updated == 0) {
            throw new BizException("该产品正被其他工位操作（并发冲突），请刷新后重试");
        }
        wo.setUpdateTime(now);
        workOrderMapper.updateById(wo);
        resp.put("finishStep", wip.getFinishStep());
        resp.put("totalStep", wip.getTotalStep());
        return resp;
    }

    /** 工序时效校验：例如等离子清洗后必须 4 小时内进入下一道工序 */
    private String checkTimeLimit(String sn, int seq) {
        if (seq == 0) {
            return null;
        }
        ProdWipLog prev = wipLogMapper.selectOne(new LambdaQueryWrapper<ProdWipLog>()
                .eq(ProdWipLog::getSn, sn)
                .eq(ProdWipLog::getSeqNo, seq - 1));
        if (prev == null || prev.getOutTime() == null || prev.getProcessCode() == null) {
            return null;
        }
        BaseProcess prevProcess = routeService.getProcess(prev.getProcessCode());
        if (prevProcess == null || prevProcess.getTimeLimitMin() == null || prevProcess.getTimeLimitMin() <= 0) {
            return null;
        }
        long minutes = Duration.between(prev.getOutTime(), LocalDateTime.now()).toMinutes();
        if (minutes > prevProcess.getTimeLimitMin()) {
            String msg = "工序时效超期：" + prevProcess.getProcessName() + " 完成后要求 "
                    + prevProcess.getTimeLimitMin() + " 分钟内流转，实际已过去 " + minutes + " 分钟";
            alarmService.raise(MesConst.Alarm.TYPE_TIME_LIMIT, MesConst.Alarm.LEVEL_HIGH,
                    "工序时效超期", msg + "（SN " + sn + "）", "WIP", sn, MesConst.Role.TEAM_LEADER);
            return msg + "，本产品需增加可靠性复检";
        }
        return null;
    }

    private void saveReport(ProdWip wip, BaseProcess process, int good, int defect, int scrap) {
        ProdReport report = new ProdReport();
        report.setWoNo(wip.getWoNo());
        report.setProductCode(wip.getProductCode());
        report.setProcessCode(process.getProcessCode());
        report.setSn(wip.getSn());
        report.setReportType("AUTO");
        report.setGoodQty(good);
        report.setDefectQty(defect);
        report.setScrapQty(scrap);
        report.setOperator(UserContext.operator());
        report.setReportTime(LocalDateTime.now());
        reportMapper.insert(report);
    }

    /** 手工报工（设备不支持联网时由操作员填报） */
    @Transactional
    public ProdReport manualReport(ProdReport report) {
        if (report.getWoNo() == null || report.getWoNo().isBlank()) {
            throw new BizException(400, "请选择工单");
        }
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, report.getWoNo()));
        if (wo == null) {
            throw new BizException(404, "工单不存在");
        }
        report.setId(null);
        report.setProductCode(wo.getProductCode());
        report.setReportType(report.getReportType() == null ? "MANUAL" : report.getReportType());
        report.setOperator(UserContext.operator());
        report.setReportTime(LocalDateTime.now());
        if (report.getGoodQty() == null) {
            report.setGoodQty(0);
        }
        if (report.getDefectQty() == null) {
            report.setDefectQty(0);
        }
        if (report.getScrapQty() == null) {
            report.setScrapQty(0);
        }
        reportMapper.insert(report);

        wo.setGoodQty((wo.getGoodQty() == null ? 0 : wo.getGoodQty()) + report.getGoodQty());
        wo.setDefectQty((wo.getDefectQty() == null ? 0 : wo.getDefectQty()) + report.getDefectQty());
        wo.setScrapQty((wo.getScrapQty() == null ? 0 : wo.getScrapQty()) + report.getScrapQty());
        wo.setDoneQty((wo.getDoneQty() == null ? 0 : wo.getDoneQty())
                + report.getGoodQty() + report.getScrapQty());
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        return report;
    }

    /** 挂起/解挂（班组长处理异常用） */
    @Transactional
    public void hold(String sn, boolean hold, String reason) {
        ProdWip wip = bySn(sn);
        wip.setHoldFlag(hold ? 1 : 0);
        wip.setUpdateTime(LocalDateTime.now());
        wipMapper.updateById(wip);
        if (hold) {
            alarmService.raise("WIP_HOLD", MesConst.Alarm.LEVEL_MIDDLE, "产品被挂起",
                    "SN " + sn + " 已挂起：" + reason, "WIP", sn, MesConst.Role.TEAM_LEADER);
        }
    }
}
