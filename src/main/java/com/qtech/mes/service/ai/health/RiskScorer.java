package com.qtech.mes.service.ai.health;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 设备健康风险评分器：纯计算，不碰数据库、不调用模型。
 *
 * 为什么不用机器学习：产线的现实要求是"维修工看得懂依据"，
 * 而不是"概率最高"。四因子加权 + 原始值可比对，权重还能按故障回溯校准，
 * 这在 1685 条过站记录的样本量下，比拟合一个模型更可信、也更可解释。
 */
@Component
@RequiredArgsConstructor
public class RiskScorer {

    private final DeviceHealthProperties props;

    public DeviceHealthRisk score(Metrics m) {
        DeviceHealthRisk risk = new DeviceHealthRisk();
        risk.setDeviceCode(m.getDeviceCode());
        risk.setDeviceName(m.getDeviceName());
        risk.setDeviceType(m.getDeviceType());
        risk.setSampleCount(m.getSampleCount());

        // 样本不足：不填 0 分，避免被读成"很健康"
        if (m.getSampleCount() < props.getMinSample()) {
            risk.setLevel("数据不足");
            risk.setInsufficientReason("统计窗口内过站样本 " + m.getSampleCount()
                    + " 条，低于判定门槛 " + props.getMinSample() + " 条");
            return risk;
        }

        double cycleScore = cycleScore(m);
        double defectScore = defectScore(m);
        double downtimeScore = downtimeScore(m);
        double checkScore = checkScore(m);

        List<HealthFactor> factors = new ArrayList<>();
        factors.add(factor("节拍漂移", cycleValue(m), props.getWeightCycle(), cycleScore));
        factors.add(factor("不良率变化", defectValue(m), props.getWeightDefect(), defectScore));
        factors.add(factor("停机频次", downtimeValue(m), props.getWeightDowntime(), downtimeScore));
        factors.add(factor("点检异常", checkValue(m), props.getWeightCheck(), checkScore));
        risk.setFactors(factors);

        // 总分 = 各因子贡献之和，保证"78 = 26+24+19+9"能被逐项核对
        int total = 0;
        for (HealthFactor f : factors) {
            total += f.getContribution();
        }
        total = Math.max(0, Math.min(total, 100));
        risk.setRiskScore(total);
        risk.setLevel(level(total));
        risk.setAdvice(advice(factors));
        return risk;
    }

    // ------------------------------------------------------------ 因子计算 --

    private double cycleScore(Metrics m) {
        if (m.getBaseCycleSec() <= 0 || m.getRecentCycleSec() <= 0) {
            return 0;
        }
        double drift = Math.abs(m.getRecentCycleSec() - m.getBaseCycleSec()) / m.getBaseCycleSec();
        return clamp01(drift / Math.max(props.getCycleFullRatio(), 0.0001));
    }

    private double defectScore(Metrics m) {
        if (m.getBaseDefectRate() < 0 || m.getRecentDefectRate() < 0) {
            return 0;
        }
        double delta = m.getRecentDefectRate() - m.getBaseDefectRate();
        if (delta <= 0) {
            return 0;
        }
        return clamp01(delta / Math.max(props.getDefectFullDelta(), 0.0001));
    }

    private double downtimeScore(Metrics m) {
        // 次数为主，停机时长折算成额外次数（每 120 分钟折 1 次），避免"停得多但停得短"被低估
        double effective = m.getDowntimeCount() + m.getDowntimeMinutes() / 120.0;
        return clamp01(effective / Math.max(props.getDowntimeFullCount(), 1));
    }

    private double checkScore(Metrics m) {
        return clamp01(m.getOpenCheckItems() / Math.max(props.getCheckFullCount(), 1));
    }

    // ------------------------------------------------------------ 文本呈现 --

    private String cycleValue(Metrics m) {
        if (m.getBaseCycleSec() <= 0 || m.getRecentCycleSec() <= 0) {
            return "无节拍样本";
        }
        double pct = (m.getRecentCycleSec() - m.getBaseCycleSec()) / m.getBaseCycleSec() * 100;
        return String.format(Locale.ROOT, "%+.1f%%（%.1fs → %.1fs）", pct,
                m.getBaseCycleSec(), m.getRecentCycleSec());
    }

    private String defectValue(Metrics m) {
        if (m.getBaseDefectRate() < 0 || m.getRecentDefectRate() < 0) {
            return "无检测样本";
        }
        return String.format(Locale.ROOT, "%.1f%% → %.1f%%",
                m.getBaseDefectRate() * 100, m.getRecentDefectRate() * 100);
    }

    private String downtimeValue(Metrics m) {
        return String.format(Locale.ROOT, "%d 次 / %d 分钟",
                m.getDowntimeCount(), m.getDowntimeMinutes());
    }

    private String checkValue(Metrics m) {
        return m.getOpenCheckItems() + " 项未闭环";
    }

    private HealthFactor factor(String name, String value, double weight, double score01) {
        HealthFactor f = new HealthFactor();
        f.setName(name);
        f.setValue(value);
        f.setWeight(weight);
        f.setContribution((int) Math.round(score01 * weight * 100));
        return f;
    }

    private String level(int total) {
        if (total >= props.getHighThreshold()) {
            return "高";
        }
        if (total >= props.getMidThreshold()) {
            return "中";
        }
        return "低";
    }

    /** 建议按"贡献最大的因子"生成；若第二因子也过 50% 则追加一句 */
    private String advice(List<HealthFactor> factors) {
        List<HealthFactor> sorted = new ArrayList<>(factors);
        sorted.sort(Comparator.comparingInt(HealthFactor::getContribution).reversed());
        HealthFactor top = sorted.get(0);
        StringBuilder sb = new StringBuilder(adviceOf(top.getName()));
        if (sorted.size() > 1) {
            HealthFactor second = sorted.get(1);
            double maxWeight = Math.max(props.getWeightCycle(),
                    Math.max(props.getWeightDefect(), Math.max(props.getWeightDowntime(), props.getWeightCheck())));
            if (maxWeight > 0 && second.getContribution() >= maxWeight * 100 * 0.5) {
                sb.append("；同时").append(adviceOf(second.getName()));
            }
        }
        return sb.toString();
    }

    private String adviceOf(String factorName) {
        return switch (factorName == null ? "" : factorName) {
            case "节拍漂移" -> "检查供料器、导轨与夹爪磨损，核对程序版本与节拍参数";
            case "不良率变化" -> "复核温度/压力/对位等工艺参数，加严首件与巡检";
            case "停机频次" -> "梳理近期停机原因，安排一次预防性保养";
            case "点检异常" -> "先处理未闭环点检项，处理完安排复检";
            default -> "安排一次现场点检确认";
        };
    }

    private double clamp01(double v) {
        if (v < 0) {
            return 0;
        }
        return Math.min(v, 1);
    }

    /**
     * 单台设备的输入指标。由 DeviceHealthService 查库后填充。
     *
     * 约定：baseCycleSec / recentCycleSec <= 0 表示无节拍样本；
     * baseDefectRate / recentDefectRate < 0 表示无检测样本。
     */
    @Data
    public static class Metrics {

        private String deviceCode;
        private String deviceName;
        private String deviceType;
        private int sampleCount;

        private double baseCycleSec;
        private double recentCycleSec;

        private double baseDefectRate = -1;
        private double recentDefectRate = -1;

        private int downtimeCount;
        private int downtimeMinutes;
        private int openCheckItems;
    }
}