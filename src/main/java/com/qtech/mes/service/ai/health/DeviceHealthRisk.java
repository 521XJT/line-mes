package com.qtech.mes.service.ai.health;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 单台设备的健康风险结果。
 *
 * riskScore 与 factors 的 contribution 之和保持一致（允许 ±1 的取整误差），
 * 这样回答里的"总分 78 = 26+24+19+9"可以被逐项核对。
 */
@Data
public class DeviceHealthRisk {

    private String deviceCode;

    private String deviceName;

    private String deviceType;

    /** 风险分 0~100；数据不足时为 null（不填 0，避免被误读成"很健康"） */
    private Integer riskScore;

    /** 高 / 中 / 低；数据不足时为 "数据不足" */
    private String level;

    /** 统计窗口内该设备的过站样本数 */
    private int sampleCount;

    private List<HealthFactor> factors = new ArrayList<>();

    /** 处置建议（按贡献最大的因子生成） */
    private String advice;

    /** 数据不足时的原因说明 */
    private String insufficientReason;
}