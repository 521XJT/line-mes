package com.qtech.mes.service.ai.health;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 设备健康评分的口径参数。
 *
 * 权重与阈值全部做成配置项（而不是硬编码常量），
 * 这样产线实际运行一段时间后可以按故障回溯结果校准，而不用改代码。
 *
 * 可用 application.yml 覆盖：
 * <pre>
 * mes:
 *   ai:
 *     health:
 *       window-days: 14
 *       weight-cycle: 0.30
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "mes.ai.health")
public class DeviceHealthProperties {

    /** 统计窗口天数（含当天，向前 N 个自然日） */
    private int windowDays = 14;

    /** 基线窗口天数（紧邻统计窗口之前，用于对比） */
    private int baselineDays = 14;

    /** 低于该过站样本数的设备判定为"数据不足" */
    private int minSample = 20;

    /** 默认返回的设备数 */
    private int topN = 5;

    /** 四因子权重，默认 30 / 30 / 25 / 15 */
    private double weightCycle = 0.30;

    private double weightDefect = 0.30;

    private double weightDowntime = 0.25;

    private double weightCheck = 0.15;

    /** 节拍漂移达到该比例即拿满分（0.20 = 20%） */
    private double cycleFullRatio = 0.20;

    /** 不良率上升达到该百分点即拿满分（0.03 = 3 个百分点） */
    private double defectFullDelta = 0.03;

    /** 停机次数（含时长折算）达到该值即拿满分 */
    private double downtimeFullCount = 15.0;

    /** 未闭环点检异常达到该数量即拿满分 */
    private double checkFullCount = 5.0;

    /** 风险等级阈值：>= highThreshold 为高，>= midThreshold 为中 */
    private int highThreshold = 70;

    private int midThreshold = 40;
}