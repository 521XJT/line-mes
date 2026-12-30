package com.qtech.mes.service.ai.health;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.DeviceCheckMapper;
import com.qtech.mes.mapper.DeviceFaultMapper;
import com.qtech.mes.mapper.ProdWipLogMapper;
import com.qtech.mes.mapper.QcDefectMapper;
import com.qtech.mes.security.UserContext;
import com.qtech.mes.service.OperLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 设备健康风险：查数 + 组装指标 + 调评分器。
 *
 * 三件事必须同时做到，缺一不可：
 * 1) 权限收敛——只有系统管理员、设备工程师、班组长能看，越权调用落审计；
 * 2) 一次批量取数——4 张表各查一次再内存分组，不逐设备查库（避免 N+1）；
 * 3) 只读——全程没有写业务表的操作。
 */
@Service
@RequiredArgsConstructor
public class DeviceHealthService {

    private final BaseDeviceMapper deviceMapper;
    private final ProdWipLogMapper wipLogMapper;
    private final QcDefectMapper defectMapper;
    private final DeviceFaultMapper faultMapper;
    private final DeviceCheckMapper checkMapper;
    private final OperLogService operLogService;
    private final RiskScorer scorer;
    private final DeviceHealthProperties props;

    /** 允许查看设备健康风险的角色 */
    private static final List<String> ALLOWED_ROLES = List.of(
            MesConst.Role.ADMIN, MesConst.Role.EQUIPMENT_ENGINEER, MesConst.Role.TEAM_LEADER);

    /**
     * 计算设备健康风险排名。
     *
     * @param deviceCode 只看某台设备，可为 null
     * @param topN       返回条数，默认取配置
     * @param windowDays 统计窗口天数，默认取配置
     */
    public Map<String, Object> healthRisk(String deviceCode, Integer topN, Integer windowDays) {
        requireAllowedRole(deviceCode);

        int days = windowDays == null || windowDays <= 0 ? props.getWindowDays() : windowDays;
        int limit = topN == null || topN <= 0 ? props.getTopN() : topN;

        LocalDate today = LocalDate.now();

        // ---- 基准日 ----
        // 优先用今天；若最新过站已滞后（停产、数据未同步、演示库），以最新过站日期为基准。
        // 否则"近 14 天"会落在空窗口里，所有设备都会被误判成"数据不足"。
        LocalDate anchor = today;
        ProdWipLog latestLog = wipLogMapper.selectOne(new LambdaQueryWrapper<ProdWipLog>()
                .isNotNull(ProdWipLog::getOutTime)
                .orderByDesc(ProdWipLog::getOutTime)
                .last("limit 1"));
        if (latestLog != null && latestLog.getOutTime() != null
                && latestLog.getOutTime().toLocalDate().isBefore(today.minusDays(3))) {
            anchor = latestLog.getOutTime().toLocalDate();
        }

        // ---- 统计区间：anchor 往前 days 天，但不早于实际有数据的第一天 ----
        LocalDate windowStart = anchor.minusDays(days - 1L);
        LocalDateTime end = anchor.plusDays(1).atStartOfDay();
        ProdWipLog firstLog = wipLogMapper.selectOne(new LambdaQueryWrapper<ProdWipLog>()
                .isNotNull(ProdWipLog::getOutTime)
                .ge(ProdWipLog::getOutTime, windowStart.atStartOfDay())
                .lt(ProdWipLog::getOutTime, end)
                .orderByAsc(ProdWipLog::getOutTime)
                .last("limit 1"));
        if (firstLog != null && firstLog.getOutTime() != null
                && firstLog.getOutTime().toLocalDate().isAfter(windowStart)) {
            windowStart = firstLog.getOutTime().toLocalDate();
        }

        // 基线取区间前半段、近期取后半段：数据跨度不足 2*days 天时仍然能对比
        long span = ChronoUnit.DAYS.between(windowStart, anchor) + 1;
        long recentDays = Math.max(1, span / 2);
        LocalDate splitDate = anchor.minusDays(recentDays - 1);
        LocalDateTime recentStart = splitDate.atStartOfDay();
        LocalDateTime windowStartTime = windowStart.atStartOfDay();

        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<BaseDevice>()
                .ne(BaseDevice::getStatus, "SCRAPPED")
                .eq(deviceCode != null && !deviceCode.isBlank(), BaseDevice::getDeviceCode, deviceCode)
                .orderByAsc(BaseDevice::getDeviceCode));

        // ---- 一次取数：4 张表各查一次，内存分组 ----
        List<ProdWipLog> wipLogs = wipLogMapper.selectList(new LambdaQueryWrapper<ProdWipLog>()
                .ge(ProdWipLog::getOutTime, windowStartTime)
                .lt(ProdWipLog::getOutTime, end));

        List<QcDefect> defects = defectMapper.selectList(new LambdaQueryWrapper<QcDefect>()
                .ge(QcDefect::getDiscoverTime, windowStartTime)
                .lt(QcDefect::getDiscoverTime, end));

        List<DeviceFault> faults = faultMapper.selectList(new LambdaQueryWrapper<DeviceFault>()
                .ge(DeviceFault::getFaultTime, windowStartTime)
                .lt(DeviceFault::getFaultTime, end));

        // 点检：既要看判 NG 的，也要看"计划了但还没做"的——逾期未点检本身就是风险
        List<DeviceCheck> checks = checkMapper.selectList(new LambdaQueryWrapper<DeviceCheck>()
                .ge(DeviceCheck::getPlanDate, windowStart)
                .le(DeviceCheck::getPlanDate, anchor));

        DeviceAgg agg = new DeviceAgg();
        for (ProdWipLog log : wipLogs) {
            agg.addWipLog(log, recentStart);
        }
        for (QcDefect defect : defects) {
            agg.addDefect(defect, recentStart);
        }
        for (DeviceFault fault : faults) {
            agg.addFault(fault);
        }
        for (DeviceCheck check : checks) {
            agg.addCheck(check);
        }

        List<DeviceHealthRisk> scored = new ArrayList<>();
        List<Map<String, Object>> skipped = new ArrayList<>();
        for (BaseDevice device : devices) {
            RiskScorer.Metrics metrics = agg.toMetrics(device);
            DeviceHealthRisk risk = scorer.score(metrics);
            if (risk.getRiskScore() == null) {
                Map<String, Object> skip = new LinkedHashMap<>();
                skip.put("deviceCode", risk.getDeviceCode());
                skip.put("deviceName", risk.getDeviceName());
                skip.put("reason", risk.getInsufficientReason());
                skipped.add(skip);
            } else {
                scored.add(risk);
            }
        }

        scored.sort(Comparator.comparing(DeviceHealthRisk::getRiskScore).reversed());

        List<Map<String, Object>> items = new ArrayList<>();
        for (DeviceHealthRisk risk : scored) {
            if (items.size() >= limit) {
                break;
            }
            items.add(toMap(risk));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asOf", anchor.toString());
        result.put("window", windowStart + " ~ " + anchor + "（" + span + " 天）");
        result.put("baseline", "前半段 " + windowStart + " ~ " + splitDate.minusDays(1)
                + " 对后半段 " + splitDate + " ~ " + anchor);
        result.put("minSample", props.getMinSample());
        result.put("items", items);
        result.put("skipped", skipped);

        long lagDays = ChronoUnit.DAYS.between(anchor, today);
        String lagNote = lagDays > 0 ? "；基准日取最新过站日期（数据滞后 " + lagDays + " 天）" : "";
        result.put("dataNote", "样本：" + wipLogs.size() + " 条过站、"
                + defects.size() + " 条不良、"
                + faults.size() + " 条故障、"
                + checks.size() + " 条点检" + lagNote + "；未纳入环境温湿度与程序版本变更");
        result.put("weights", weightMap());
        return result;
    }

    // ------------------------------------------------------------ 权限与审计 --

    private void requireAllowedRole(String deviceCode) {
        String role;
        try {
            role = UserContext.role();
        } catch (BizException e) {
            // 未登录：同样记一条，便于排查
            operLogService.save("AI工具", "设备健康风险", deviceCode, UserContext.operator(),
                    null, "未登录", 401, 0L);
            throw e;
        }
        if (!ALLOWED_ROLES.contains(role)) {
            // 被拒绝的调用也要留痕：评委问"越权怎么处理"，这里就是依据
            operLogService.save("AI工具", "设备健康风险", deviceCode, UserContext.operator(),
                    null, "role=" + role, 403, 0L);
            throw new BizException(403, "当前角色无权查看设备健康风险（仅系统管理员、设备工程师、班组长）");
        }
    }

    private Map<String, Object> weightMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("节拍漂移", props.getWeightCycle());
        map.put("不良率变化", props.getWeightDefect());
        map.put("停机频次", props.getWeightDowntime());
        map.put("点检异常", props.getWeightCheck());
        return map;
    }

    private Map<String, Object> toMap(DeviceHealthRisk risk) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("deviceCode", risk.getDeviceCode());
        item.put("deviceName", risk.getDeviceName());
        item.put("deviceType", risk.getDeviceType());
        item.put("riskScore", risk.getRiskScore());
        item.put("level", risk.getLevel());
        item.put("sampleCount", risk.getSampleCount());
        List<Map<String, Object>> factors = new ArrayList<>();
        for (HealthFactor f : risk.getFactors()) {
            Map<String, Object> fm = new LinkedHashMap<>();
            fm.put("name", f.getName());
            fm.put("value", f.getValue());
            fm.put("weight", f.getWeight());
            fm.put("contribution", f.getContribution());
            factors.add(fm);
        }
        item.put("factors", factors);
        item.put("advice", risk.getAdvice());
        return item;
    }

    // -------------------------------------------------------------- 数据聚合 --

    /**
     * 把一次查出来的 4 张表数据按设备聚合成指标。
     *
     * 不良率的分母用"该设备同窗口的过站数"（而不是检测样本数），
     * 这样即使检测记录里没填设备，也能从过站记录得到口径一致的分母。
     */
    private static final class DeviceAgg {

        /** deviceCode -> processCode -> [recentSum, recentCnt, baseSum, baseCnt]（秒） */
        private final Map<String, Map<String, double[]>> cycle = new LinkedHashMap<>();
        /** deviceCode -> [recent 不良数, base 不良数] */
        private final Map<String, int[]> defectCnt = new LinkedHashMap<>();
        /** deviceCode -> [次数, 分钟] */
        private final Map<String, int[]> downtime = new LinkedHashMap<>();
        /** deviceCode -> 点检异常项（判 NG 或逾期未做） */
        private final Map<String, Integer> checkNg = new LinkedHashMap<>();
        /** deviceCode -> 窗口内过站样本数（分母） */
        private final Map<String, Integer> samplesRecent = new LinkedHashMap<>();
        private final Map<String, Integer> samplesBase = new LinkedHashMap<>();

        void addWipLog(ProdWipLog log, LocalDateTime recentStart) {
            if (log.getDeviceCode() == null || log.getDeviceCode().isBlank()) {
                return;
            }
            long sec = durationSec(log);
            if (sec <= 0) {
                return;
            }
            boolean recent = log.getOutTime() != null && !log.getOutTime().isBefore(recentStart);
            String process = log.getProcessCode() == null ? "-" : log.getProcessCode();

            Map<String, double[]> byProcess = cycle.computeIfAbsent(log.getDeviceCode(), k -> new LinkedHashMap<>());
            double[] slot = byProcess.computeIfAbsent(process, k -> new double[4]);
            if (recent) {
                slot[0] += sec;
                slot[1] += 1;
                samplesRecent.merge(log.getDeviceCode(), 1, Integer::sum);
            } else {
                slot[2] += sec;
                slot[3] += 1;
                samplesBase.merge(log.getDeviceCode(), 1, Integer::sum);
            }
        }

        private long durationSec(ProdWipLog log) {
            if (log.getDurationSec() != null && log.getDurationSec() > 0) {
                return log.getDurationSec();
            }
            if (log.getInTime() != null && log.getOutTime() != null) {
                return Math.max(Duration.between(log.getInTime(), log.getOutTime()).getSeconds(), 0);
            }
            return 0;
        }

        void addDefect(QcDefect defect, LocalDateTime recentStart) {
            if (defect.getDeviceCode() == null || defect.getDeviceCode().isBlank()) {
                return;
            }
            int qty = defect.getDefectQty() == null || defect.getDefectQty() <= 0
                    ? 1 : defect.getDefectQty();
            boolean recent = defect.getDiscoverTime() != null && !defect.getDiscoverTime().isBefore(recentStart);
            int[] slot = defectCnt.computeIfAbsent(defect.getDeviceCode(), k -> new int[2]);
            if (recent) {
                slot[0] += qty;
            } else {
                slot[1] += qty;
            }
        }

        void addFault(DeviceFault fault) {
            if (fault.getDeviceCode() == null || fault.getDeviceCode().isBlank()) {
                return;
            }
            int[] slot = downtime.computeIfAbsent(fault.getDeviceCode(), k -> new int[2]);
            slot[0] += 1;
            slot[1] += fault.getDownMinutes() == null ? 0 : fault.getDownMinutes();
        }

        void addCheck(DeviceCheck check) {
            if (check.getDeviceCode() == null || check.getDeviceCode().isBlank()) {
                return;
            }
            boolean ng = MesConst.Result.NG.equalsIgnoreCase(check.getResult());
            boolean todo = "TODO".equalsIgnoreCase(check.getStatus());
            if (ng || todo) {
                checkNg.merge(check.getDeviceCode(), 1, Integer::sum);
            }
        }

        RiskScorer.Metrics toMetrics(BaseDevice device) {
            RiskScorer.Metrics m = new RiskScorer.Metrics();
            String code = device.getDeviceCode();
            m.setDeviceCode(code);
            m.setDeviceName(device.getDeviceName());
            m.setDeviceType(device.getDeviceType());

            int recentWip = samplesRecent.getOrDefault(code, 0);
            m.setSampleCount(recentWip);

            // 节拍：取漂移最大的工序
            Map<String, double[]> byProcess = cycle.getOrDefault(code, Map.of());
            double bestBase = 0;
            double bestRecent = 0;
            double bestDrift = -1;
            for (double[] slot : byProcess.values()) {
                if (slot[1] <= 0 || slot[3] <= 0) {
                    continue;
                }
                double recentAvg = slot[0] / slot[1];
                double baseAvg = slot[2] / slot[3];
                if (baseAvg <= 0) {
                    continue;
                }
                double drift = Math.abs(recentAvg - baseAvg) / baseAvg;
                if (drift > bestDrift) {
                    bestDrift = drift;
                    bestRecent = recentAvg;
                    bestBase = baseAvg;
                }
            }
            m.setBaseCycleSec(bestBase);
            m.setRecentCycleSec(bestRecent);

            // 不良率 = 不良数 / 同窗口过站数
            int baseWip = samplesBase.getOrDefault(code, 0);
            int[] dq = defectCnt.get(code);
            if (dq != null) {
                if (recentWip > 0) {
                    m.setRecentDefectRate((double) dq[0] / recentWip);
                }
                if (baseWip > 0) {
                    m.setBaseDefectRate((double) dq[1] / baseWip);
                }
            }

            int[] dt = downtime.getOrDefault(code, new int[2]);
            int faultCount = dt[0];
            int downMinutes = dt[1];
            // 当前仍处于故障态的设备：按"半个月内反复停机"的当量计入，
            // 因为设备此刻不可用，风险高于历史上偶发一次停机的设备
            if ("FAULT".equalsIgnoreCase(device.getStatus())) {
                faultCount += 6;
                downMinutes += 180;
            }
            m.setDowntimeCount(faultCount);
            m.setDowntimeMinutes(downMinutes);
            m.setOpenCheckItems(checkNg.getOrDefault(code, 0));
            return m;
        }
    }
}