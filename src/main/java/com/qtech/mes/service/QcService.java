package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.BaseSpcParam;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.entity.QcInspect;
import com.qtech.mes.entity.QcSpcData;
import com.qtech.mes.mapper.BaseSpcParamMapper;
import com.qtech.mes.mapper.ProdWipMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.mapper.QcDefectMapper;
import com.qtech.mes.mapper.QcInspectMapper;
import com.qtech.mes.mapper.QcSpcDataMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 品质管理服务：检测记录、不良管理（5Why 闭环）、SPC 统计、柏拉图分析。
 */
@Service
@RequiredArgsConstructor
public class QcService {

    private final QcInspectMapper inspectMapper;
    private final QcDefectMapper defectMapper;
    private final QcSpcDataMapper spcMapper;
    private final BaseSpcParamMapper spcParamMapper;
    private final ProdWipMapper wipMapper;
    private final ProdWorkOrderMapper workOrderMapper;
    private final AlarmService alarmService;

    // ------------------------------------------------------------ 检测记录 --

    @Transactional
    public QcInspect inspect(QcInspect inspect) {
        if (inspect.getSn() != null && !inspect.getSn().isBlank()) {
            ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>()
                    .eq(ProdWip::getSn, inspect.getSn()));
            if (wip == null) {
                throw new BizException(404, "产品二维码不存在: " + inspect.getSn());
            }
            inspect.setWoNo(wip.getWoNo());
            inspect.setProductCode(wip.getProductCode());
            if (inspect.getProcessCode() == null) {
                inspect.setProcessCode(wip.getCurrentProcessCode());
            }
        }
        inspect.setId(null);
        inspect.setInspector(inspect.getInspector() == null ? UserContext.operator() : inspect.getInspector());
        inspect.setInspectTime(inspect.getInspectTime() == null ? LocalDateTime.now() : inspect.getInspectTime());
        if (inspect.getResult() == null) {
            inspect.setResult(MesConst.Result.PASS);
        }
        inspectMapper.insert(inspect);

        if (MesConst.Result.NG.equalsIgnoreCase(inspect.getResult())) {
            QcDefect defect = new QcDefect();
            defect.setDefectNo(genDefectNo());
            defect.setWoNo(inspect.getWoNo());
            defect.setSn(inspect.getSn());
            defect.setProductCode(inspect.getProductCode());
            defect.setProcessCode(inspect.getProcessCode());
            defect.setDeviceCode(inspect.getDeviceCode());
            defect.setDefectCode(inspect.getDefectCode());
            defect.setDefectName(inspect.getDefectDesc());
            defect.setDefectQty(inspect.getDefectQty() == null ? 1 : inspect.getDefectQty());
            defect.setDefectDesc(inspect.getDefectDesc());
            defect.setDiscoverer(inspect.getInspector());
            defect.setDiscoverTime(inspect.getInspectTime());
            defect.setHandleStatus(MesConst.Defect.OPEN);
            defectMapper.insert(defect);
            alarmService.raise(MesConst.Alarm.TYPE_DEFECT_RATE, MesConst.Alarm.LEVEL_MIDDLE,
                    "检验判 NG：" + inspect.getInspectType(),
                    inspect.getDefectDesc() + "（SN " + inspect.getSn() + "）",
                    "SN", inspect.getSn(), MesConst.Role.QC);
        }
        return inspect;
    }

    private String genDefectNo() {
        return "DF" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"));
    }

    public Page<QcInspect> inspectPage(long pageNum, long pageSize, String type, String result) {
        return inspectMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<QcInspect>()
                .eq(type != null && !type.isBlank(), QcInspect::getInspectType, type)
                .eq(result != null && !result.isBlank(), QcInspect::getResult, result)
                .orderByDesc(QcInspect::getInspectTime));
    }

    // ------------------------------------------------------------ 不良管理 --

    @Transactional
    public QcDefect saveDefect(QcDefect defect) {
        defect.setId(null);
        defect.setDefectNo(genDefectNo());
        defect.setDiscoverer(defect.getDiscoverer() == null ? UserContext.operator() : defect.getDiscoverer());
        defect.setDiscoverTime(defect.getDiscoverTime() == null ? LocalDateTime.now() : defect.getDiscoverTime());
        defect.setHandleStatus(MesConst.Defect.OPEN);
        if (defect.getDefectQty() == null) {
            defect.setDefectQty(1);
        }
        if (defect.getSn() != null && !defect.getSn().isBlank()) {
            ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>().eq(ProdWip::getSn, defect.getSn()));
            if (wip != null) {
                defect.setWoNo(wip.getWoNo());
                defect.setProductCode(wip.getProductCode());
                if (defect.getProcessCode() == null) {
                    defect.setProcessCode(wip.getCurrentProcessCode());
                }
            }
        }
        defectMapper.insert(defect);
        return defect;
    }

    /** 按不良单号查询（AI 助手处置前先核对） */
    public QcDefect findByNo(String defectNo) {
        if (defectNo == null || defectNo.isBlank()) {
            return null;
        }
        return defectMapper.selectOne(new LambdaQueryWrapper<QcDefect>()
                .eq(QcDefect::getDefectNo, defectNo.trim().toUpperCase())
                .last("limit 1"));
    }

    /**
     * 不良处置：返修 / 报废 / 让步接收。
     * 返修 → 在制品标记为 REPAIR，操作员可重新过站复测；
     * 报废 → 在制品终止流转并计入工单报废数。
     */
    @Transactional
    public QcDefect handleDefect(Long id, String handleType, String remark) {
        QcDefect defect = defectMapper.selectById(id);
        if (defect == null) {
            throw new BizException(404, "不良记录不存在");
        }
        defect.setHandleType(handleType);
        defect.setHandleStatus(MesConst.Defect.HANDLING);
        defect.setVerifyResult(remark);
        if (defect.getDiscoverTime() != null) {
            defect.setCostMinutes((int) java.time.Duration.between(defect.getDiscoverTime(),
                    LocalDateTime.now()).toMinutes());
        }
        defectMapper.updateById(defect);

        if (defect.getSn() != null) {
            ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>().eq(ProdWip::getSn, defect.getSn()));
            if (wip != null) {
                if (MesConst.Defect.TYPE_SCRAP.equals(handleType)) {
                    wip.setStatus(MesConst.Wip.SCRAP);
                    wip.setUpdateTime(LocalDateTime.now());
                    wipMapper.updateById(wip);
                    ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                            .eq(ProdWorkOrder::getWoNo, wip.getWoNo()));
                    if (wo != null) {
                        wo.setScrapQty((wo.getScrapQty() == null ? 0 : wo.getScrapQty()) + 1);
                        wo.setUpdateTime(LocalDateTime.now());
                        workOrderMapper.updateById(wo);
                    }
                } else if (MesConst.Defect.TYPE_REPAIR.equals(handleType)) {
                    wip.setStatus(MesConst.Wip.REPAIR);
                    wip.setUpdateTime(LocalDateTime.now());
                    wipMapper.updateById(wip);
                } else {
                    // 让步接收：继续正常流转
                    wip.setStatus(MesConst.Wip.WAITING);
                    wip.setUpdateTime(LocalDateTime.now());
                    wipMapper.updateById(wip);
                }
            }
        }
        return defect;
    }

    /** 录入 5Why 根因分析 */
    @Transactional
    public QcDefect fiveWhy(Long id, QcDefect req) {
        QcDefect defect = defectMapper.selectById(id);
        if (defect == null) {
            throw new BizException(404, "不良记录不存在");
        }
        defect.setWhy1(req.getWhy1());
        defect.setWhy2(req.getWhy2());
        defect.setWhy3(req.getWhy3());
        defect.setWhy4(req.getWhy4());
        defect.setWhy5(req.getWhy5());
        defect.setRootCause(req.getRootCause());
        defect.setCountermeasure(req.getCountermeasure());
        defect.setOwner(req.getOwner());
        defect.setDueDate(req.getDueDate());
        defect.setHandleStatus(MesConst.Defect.HANDLING);
        defectMapper.updateById(defect);
        return defect;
    }

    /** 改善效果验证并闭环 */
    @Transactional
    public QcDefect verify(Long id, String verifyResult) {
        QcDefect defect = defectMapper.selectById(id);
        if (defect == null) {
            throw new BizException(404, "不良记录不存在");
        }
        defect.setVerifyResult(verifyResult);
        defect.setHandleStatus(MesConst.Defect.CLOSED);
        defect.setCloseTime(LocalDateTime.now());
        if (defect.getDiscoverTime() != null) {
            defect.setCostMinutes((int) java.time.Duration.between(defect.getDiscoverTime(),
                    defect.getCloseTime()).toMinutes());
        }
        defectMapper.updateById(defect);
        return defect;
    }

    public Page<QcDefect> defectPage(long pageNum, long pageSize, String status, String woNo) {
        return defectMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<QcDefect>()
                .eq(status != null && !status.isBlank(), QcDefect::getHandleStatus, status)
                .eq(woNo != null && !woNo.isBlank(), QcDefect::getWoNo, woNo)
                .orderByDesc(QcDefect::getDiscoverTime));
    }

    public QcDefect defectById(Long id) {
        QcDefect defect = defectMapper.selectById(id);
        if (defect == null) {
            throw new BizException(404, "不良记录不存在");
        }
        return defect;
    }

    // ---------------------------------------------------------------- SPC --

    @Transactional
    public QcSpcData addSpcData(QcSpcData data) {
        if (data.getParamCode() == null) {
            throw new BizException(400, "请选择监控参数");
        }
        BaseSpcParam param = spcParamMapper.selectOne(new LambdaQueryWrapper<BaseSpcParam>()
                .eq(BaseSpcParam::getParamCode, data.getParamCode()));
        if (param != null) {
            data.setParamName(param.getParamName());
            data.setUsl(data.getUsl() == null ? param.getUsl() : data.getUsl());
            data.setLsl(data.getLsl() == null ? param.getLsl() : data.getLsl());
            data.setTargetValue(data.getTargetValue() == null ? param.getTargetValue() : data.getTargetValue());
            if (data.getProcessCode() == null) {
                data.setProcessCode(param.getProcessCode());
            }
        }
        data.setId(null);
        data.setSampleTime(data.getSampleTime() == null ? LocalDateTime.now() : data.getSampleTime());
        data.setOperator(data.getOperator() == null ? UserContext.operator() : data.getOperator());
        data.setDataSource(data.getDataSource() == null ? "MANUAL" : data.getDataSource());
        spcMapper.insert(data);

        if (param != null && param.getUsl() != null && param.getLsl() != null) {
            double v = data.getParamValue().doubleValue();
            if (v > param.getUsl().doubleValue() || v < param.getLsl().doubleValue()) {
                alarmService.raise(MesConst.Alarm.TYPE_SPC_OUT, MesConst.Alarm.LEVEL_HIGH,
                        "SPC 超规：" + param.getParamName(),
                        "实测值 " + v + param.getUnit() + "，规格 " + param.getLsl() + " ~ " + param.getUsl(),
                        "SPC", param.getParamCode(), MesConst.Role.QC);
            }
        }
        return data;
    }

    /**
     * 生成管制图数据：中心线 CL、控制限 UCL/LCL（按移动极差估计标准差），
     * 并给出判异点（QC 七大手法中的控制图判异规则）。
     */
    public Map<String, Object> controlChart(String paramCode, int limit) {
        BaseSpcParam param = spcParamMapper.selectOne(new LambdaQueryWrapper<BaseSpcParam>()
                .eq(BaseSpcParam::getParamCode, paramCode));
        List<QcSpcData> rows = spcMapper.selectList(new LambdaQueryWrapper<QcSpcData>()
                .eq(QcSpcData::getParamCode, paramCode)
                .orderByDesc(QcSpcData::getSampleTime)
                .last("limit " + limit));
        java.util.Collections.reverse(rows);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paramCode", paramCode);
        result.put("paramName", param != null ? param.getParamName() : paramCode);
        result.put("unit", param == null ? "" : param.getUnit());
        List<Map<String, Object>> points = new ArrayList<>();
        if (rows.isEmpty()) {
            result.put("points", points);
            result.put("message", "暂无 SPC 数据");
            return result;
        }

        int n = rows.size();
        double sum = 0;
        for (QcSpcData r : rows) {
            sum += r.getParamValue().doubleValue();
        }
        double mean = sum / n;
        double mrSum = 0;
        for (int i = 1; i < n; i++) {
            mrSum += Math.abs(rows.get(i).getParamValue().doubleValue()
                    - rows.get(i - 1).getParamValue().doubleValue());
        }
        double mrBar = n > 1 ? mrSum / (n - 1) : 0;
        double sigma = mrBar > 0 ? mrBar / 1.128 : 0;
        if (sigma == 0) {
            double variance = 0;
            for (QcSpcData r : rows) {
                variance += Math.pow(r.getParamValue().doubleValue() - mean, 2);
            }
            sigma = Math.sqrt(variance / n);
        }
        double ucl = mean + 3 * sigma;
        double lcl = mean - 3 * sigma;
        double ucl2 = mean + 2 * sigma;
        double lcl2 = mean - 2 * sigma;

        List<String> violations = new ArrayList<>();
        int specViolations = 0;
        int sameSide = 0;
        int lastSide = 0;
        int trend = 0;
        int lastTrend = 0;
        for (int i = 0; i < n; i++) {
            QcSpcData row = rows.get(i);
            double v = row.getParamValue().doubleValue();
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("index", i + 1);
            point.put("value", v);
            point.put("time", row.getSampleTime());
            point.put("sn", row.getSn());
            point.put("outOfControl", v > ucl || v < lcl);
            if ((boolean) point.get("outOfControl")) {
                violations.add("第 " + (i + 1) + " 点 " + round(v) + " 超出 3σ 控制限");
            }
            // 规格限判定：超出 USL/LSL 属不可接受风险，即使仍在控制限内也必须提示
            if ((param != null && param.getUsl() != null && v > param.getUsl().doubleValue())
                    || (param != null && param.getLsl() != null && v < param.getLsl().doubleValue())) {
                specViolations++;
                violations.add("第 " + (i + 1) + " 点 " + round(v) + " 超出规格限（LSL "
                        + param.getLsl() + " / USL " + param.getUsl() + "），存在不良风险");
            }
            // 判异规则：连续 7 点在中心线同一侧
            int side = v > mean ? 1 : (v < mean ? -1 : 0);
            if (side != 0 && side == lastSide) {
                sameSide++;
                if (sameSide >= 7) {
                    violations.add("第 " + (i - 5) + "~" + (i + 1) + " 点连续 7 点位于中心线同一侧");
                }
            } else {
                sameSide = 1;
            }
            lastSide = side;
            // 判异规则：连续 7 点递增或递减
            if (i > 0) {
                int dir = Double.compare(v, rows.get(i - 1).getParamValue().doubleValue());
                if (dir != 0 && dir == lastTrend) {
                    trend++;
                    if (trend >= 6) {
                        violations.add("第 " + (i - 5) + "~" + (i + 1) + " 点呈连续单调趋势");
                    }
                } else {
                    trend = 1;
                }
                lastTrend = dir;
            }
            // 判异规则：连续 3 点中 2 点超出 2σ
            if (i >= 2) {
                int beyond = 0;
                for (int k = i - 2; k <= i; k++) {
                    double vv = rows.get(k).getParamValue().doubleValue();
                    if (vv > ucl2 || vv < lcl2) {
                        beyond++;
                    }
                }
                if (beyond >= 2) {
                    violations.add("第 " + (i - 1) + "~" + (i + 1) + " 点中 2 点超出 2σ（预警）");
                }
            }
            points.add(point);
        }

        double usl = param != null && param.getUsl() != null ? param.getUsl().doubleValue() : Double.NaN;
        double lsl = param != null && param.getLsl() != null ? param.getLsl().doubleValue() : Double.NaN;
        result.put("points", points);
        result.put("from", rows.get(0).getSampleTime().toLocalDate().toString());
        result.put("asOf", rows.get(n - 1).getSampleTime().toLocalDate().toString());
        result.put("cl", round(mean));
        result.put("ucl", round(ucl));
        result.put("lcl", round(lcl));
        result.put("sigma", round(sigma));
        result.put("usl", Double.isNaN(usl) ? null : round(usl));
        result.put("lsl", Double.isNaN(lsl) ? null : round(lsl));
        result.put("qty", n);
        result.put("violationCount", violations.size());
        result.put("specViolationCount", specViolations);
        result.put("violations", violations.size() > 20 ? violations.subList(0, 20) : violations);
        if (!Double.isNaN(usl) && !Double.isNaN(lsl) && sigma > 0) {
            double cp = (usl - lsl) / (6 * sigma);
            double cpk = Math.min((usl - mean) / (3 * sigma), (mean - lsl) / (3 * sigma));
            result.put("cp", round(cp));
            result.put("cpk", round(cpk));
            result.put("capability", cpk >= 1.33 ? "过程能力充足" : (cpk >= 1.0 ? "过程能力尚可，需改善" : "过程能力不足，需立即改善"));
        }
        return result;
    }

    private double round(double v) {
        return BigDecimal.valueOf(v).setScale(3, RoundingMode.HALF_UP).doubleValue();
    }

    public Page<QcSpcData> spcPage(long pageNum, long pageSize, String paramCode) {
        return spcMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<QcSpcData>()
                .eq(paramCode != null && !paramCode.isBlank(), QcSpcData::getParamCode, paramCode)
                .orderByDesc(QcSpcData::getSampleTime));
    }

    // ------------------------------------------------------------ 柏拉图 --

    /**
     * 不良柏拉图（QC 七大手法）：按不良现象统计并累计百分比，找出 TOP 问题。
     */
    public Map<String, Object> pareto(int days, String woNo) {
        int window = Math.max(days, 1);
        LocalDate end = latestDefectDate(woNo);
        LocalDate start = end.minusDays(window - 1L);
        List<QcDefect> defects = defectMapper.selectList(new LambdaQueryWrapper<QcDefect>()
                .ge(QcDefect::getDiscoverTime, start.atStartOfDay())
                .lt(QcDefect::getDiscoverTime, end.plusDays(1).atStartOfDay())
                .eq(woNo != null && !woNo.isBlank(), QcDefect::getWoNo, woNo));
        Map<String, Integer> counter = new LinkedHashMap<>();
        for (QcDefect d : defects) {
            String key = d.getDefectName() != null ? d.getDefectName()
                    : (d.getDefectCode() == null ? "未分类" : d.getDefectCode());
            counter.merge(key, d.getDefectQty() == null ? 1 : d.getDefectQty(), Integer::sum);
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counter.entrySet());
        entries.sort((a, b) -> b.getValue() - a.getValue());
        int total = entries.stream().mapToInt(Map.Entry::getValue).sum();
        List<Map<String, Object>> items = new ArrayList<>();
        int cumulative = 0;
        for (Map.Entry<String, Integer> e : entries) {
            cumulative += e.getValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", e.getKey());
            item.put("count", e.getValue());
            item.put("percent", total == 0 ? 0 : round(e.getValue() * 100.0 / total));
            item.put("cumulative", total == 0 ? 0 : round(cumulative * 100.0 / total));
            items.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("items", items);
        result.put("days", days);
        result.put("asOf", end.toString());
        result.put("from", start.toString());
        return result;
    }

    /** 各工序不良分布 */
    public List<Map<String, Object>> defectByProcess(int days) {
        int window = Math.max(days, 1);
        LocalDate end = latestDefectDate(null);
        LocalDate start = end.minusDays(window - 1L);
        List<QcDefect> defects = defectMapper.selectList(new LambdaQueryWrapper<QcDefect>()
                .ge(QcDefect::getDiscoverTime, start.atStartOfDay())
                .lt(QcDefect::getDiscoverTime, end.plusDays(1).atStartOfDay()));
        Map<String, Integer> counter = new LinkedHashMap<>();
        for (QcDefect d : defects) {
            counter.merge(d.getProcessCode() == null ? "未标注" : d.getProcessCode(),
                    d.getDefectQty() == null ? 1 : d.getDefectQty(), Integer::sum);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        counter.forEach((k, v) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("processCode", k);
            item.put("count", v);
            list.add(item);
        });
        list.sort((a, b) -> ((Number) b.get("count")).intValue() - ((Number) a.get("count")).intValue());
        return list;
    }

    /** 最近一次不良记录的发生日期；演示库过期时以最后一个有数据的日子为截止日。 */
    private LocalDate latestDefectDate(String woNo) {
        QcDefect last = defectMapper.selectOne(new LambdaQueryWrapper<QcDefect>()
                .eq(woNo != null && !woNo.isBlank(), QcDefect::getWoNo, woNo)
                .orderByDesc(QcDefect::getDiscoverTime)
                .last("limit 1"));
        return last == null || last.getDiscoverTime() == null ? LocalDate.now() : last.getDiscoverTime().toLocalDate();
    }
}
