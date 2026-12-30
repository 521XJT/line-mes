package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.BaseProduct;
import com.qtech.mes.entity.ProdMaterialRecord;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.entity.QcInspect;
import com.qtech.mes.entity.QcSpcData;
import com.qtech.mes.mapper.BaseProductMapper;
import com.qtech.mes.mapper.ProdMaterialRecordMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.mapper.QcDefectMapper;
import com.qtech.mes.mapper.QcInspectMapper;
import com.qtech.mes.mapper.QcSpcDataMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全链路追溯服务 —— 系统核心亮点。
 *
 * 输入一个产品二维码，输出：所属工单、所用物料批次、每道工序的操作人/设备/时间/结果、
 * 检测记录、不良与返修记录、SPC 数据，形成完整的"产品履历"。
 */
@Service
@RequiredArgsConstructor
public class TraceService {

    private final WipService wipService;
    private final ProdWorkOrderMapper workOrderMapper;
    private final ProdMaterialRecordMapper materialRecordMapper;
    private final QcInspectMapper inspectMapper;
    private final QcDefectMapper defectMapper;
    private final QcSpcDataMapper spcMapper;
    private final BaseProductMapper productMapper;

    public Map<String, Object> trace(String sn) {
        ProdWip wip = wipService.bySn(sn);
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, wip.getWoNo()));
        BaseProduct product = productMapper.selectOne(new LambdaQueryWrapper<BaseProduct>()
                .eq(BaseProduct::getProductCode, wip.getProductCode()));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sn", sn);
        result.put("wip", wip);
        result.put("workOrder", wo);
        result.put("product", product);
        result.put("statusText", statusText(wip.getStatus()));
        result.put("progress", wip.getTotalStep() == null || wip.getTotalStep() == 0 ? 0
                : Math.round((wip.getFinishStep() == null ? 0 : wip.getFinishStep()) * 100.0 / wip.getTotalStep()));

        List<ProdWipLog> logs = wipService.logsOf(sn);
        result.put("processLogs", logs);

        List<QcInspect> inspects = inspectMapper.selectList(new LambdaQueryWrapper<QcInspect>()
                .eq(QcInspect::getSn, sn)
                .orderByAsc(QcInspect::getInspectTime));
        result.put("inspections", inspects);

        List<QcDefect> defects = defectMapper.selectList(new LambdaQueryWrapper<QcDefect>()
                .eq(QcDefect::getSn, sn)
                .orderByAsc(QcDefect::getDiscoverTime));
        result.put("defects", defects);

        List<QcSpcData> spc = spcMapper.selectList(new LambdaQueryWrapper<QcSpcData>()
                .eq(QcSpcData::getSn, sn)
                .orderByAsc(QcSpcData::getSampleTime));
        result.put("spcData", spc);

        List<ProdMaterialRecord> materials = materialRecordMapper.selectList(
                new LambdaQueryWrapper<ProdMaterialRecord>()
                        .eq(ProdMaterialRecord::getWoNo, wip.getWoNo())
                        .eq(ProdMaterialRecord::getCheckResult, MesConst.Result.MATCH)
                        .orderByAsc(ProdMaterialRecord::getFeedTime));
        result.put("materials", materials);

        result.put("conclusion", conclusion(wip, logs, defects, inspects));
        return result;
    }

    private String statusText(String status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case MesConst.Wip.WAITING -> "在制";
            case MesConst.Wip.PROCESSING -> "加工中";
            case MesConst.Wip.DEFECT -> "不良待处理";
            case MesConst.Wip.REPAIR -> "返修中";
            case MesConst.Wip.SCRAP -> "已报废";
            case MesConst.Wip.FINISHED -> "已完工入库";
            default -> status;
        };
    }

    private String conclusion(ProdWip wip, List<ProdWipLog> logs, List<QcDefect> defects, List<QcInspect> inspects) {
        if (MesConst.Wip.SCRAP.equals(wip.getStatus())) {
            return "该产品已判定报废，不可交付客户";
        }
        if (!defects.isEmpty()) {
            long open = defects.stream().filter(d -> !MesConst.Defect.CLOSED.equals(d.getHandleStatus())).count();
            return open > 0
                    ? "该产品存在 " + defects.size() + " 条不良记录，其中 " + open + " 条尚未闭环"
                    : "该产品曾发生 " + defects.size() + " 条不良，已完成闭环处理";
        }
        if (MesConst.Wip.DEFECT.equals(wip.getStatus())) {
            return "该产品在[" + (wip.getCurrentProcessName() == null ? "当前工序" : wip.getCurrentProcessName())
                    + "]判为不良，等待 QC 判定返修或报废";
        }
        if (MesConst.Wip.REPAIR.equals(wip.getStatus())) {
            return "该产品已由 QC 放行返修，返修完成后可重新过站复测";
        }
        boolean allPass = inspects.stream().allMatch(i -> MesConst.Result.PASS.equalsIgnoreCase(i.getResult()));
        if (!inspects.isEmpty() && !allPass) {
            return "检测记录中存在 NG 项，请重点复核";
        }
        if (MesConst.Wip.FINISHED.equals(wip.getStatus())) {
            return "全流程 " + logs.size() + " 道工序记录完整，检测合格，可正常交付";
        }
        return "在制中，当前已完成 " + logs.size() + " 道工序，流向正常";
    }

    /** 反向追溯：某批物料被哪些工单使用（出现来料问题时快速圈定受影响产品） */
    public Map<String, Object> traceByBatch(String batchNo) {
        List<ProdMaterialRecord> records = materialRecordMapper.selectList(
                new LambdaQueryWrapper<ProdMaterialRecord>()
                        .eq(ProdMaterialRecord::getMaterialBatch, batchNo)
                        .orderByAsc(ProdMaterialRecord::getFeedTime));
        if (records.isEmpty()) {
            throw new BizException(404, "系统中没有找到批次 " + batchNo + " 的上料记录");
        }
        List<String> woNos = new ArrayList<>();
        records.forEach(r -> {
            if (!woNos.contains(r.getWoNo())) {
                woNos.add(r.getWoNo());
            }
        });
        List<Map<String, Object>> affected = new ArrayList<>();
        for (String woNo : woNos) {
            ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                    .eq(ProdWorkOrder::getWoNo, woNo));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("woNo", woNo);
            item.put("productCode", wo == null ? null : wo.getProductCode());
            item.put("productName", wo == null ? null : wo.getProductName());
            item.put("woStatus", wo == null ? null : wo.getStatus());
            item.put("doneQty", wo == null ? 0 : wo.getDoneQty());
            affected.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batchNo", batchNo);
        result.put("records", records);
        result.put("affectedWorkOrders", affected);
        result.put("affectedCount", affected.size());
        return result;
    }

    /** 工单级追溯概况 */
    public Map<String, Object> traceByWo(String woNo) {
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, woNo));
        if (wo == null) {
            throw new BizException(404, "工单不存在: " + woNo);
        }
        List<ProdWip> wips = wipService.page(1, 500, null, woNo).getRecords();
        List<ProdWipLog> logs = wipService.logsOf(woNo + "-00001");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workOrder", wo);
        result.put("wipCount", wips.size());
        result.put("finishedCount", wips.stream()
                .filter(w -> MesConst.Wip.FINISHED.equals(w.getStatus())).count());
        result.put("defectCount", wips.stream()
                .filter(w -> MesConst.Wip.DEFECT.equals(w.getStatus())
                        || MesConst.Wip.SCRAP.equals(w.getStatus())).count());
        result.put("sampleProcessLogs", logs);
        return result;
    }
}
