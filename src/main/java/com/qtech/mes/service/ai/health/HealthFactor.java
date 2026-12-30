package com.qtech.mes.service.ai.health;

import lombok.Data;

/**
 * 设备健康风险的单因子明细。
 *
 * 设计要点：value 保留"原始值文本"（如 "+18.4%"、"11 次 / 320 分钟"），
 * 让维修工能看到依据，而不是只给一个黑箱分数。
 */
@Data
public class HealthFactor {

    /** 因子名称：节拍漂移 / 不良率变化 / 停机频次 / 点检异常 */
    private String name;

    /** 原始值文本，用于回答里展示依据 */
    private String value;

    /** 权重，例如 0.30 */
    private double weight;

    /** 该因子对总分的贡献（整数分，所有因子贡献之和 = 总分） */
    private int contribution;
}