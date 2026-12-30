package com.qtech.mes.service.ai.health;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RiskScorer 单元测试。
 *
 * 评分器是纯计算（不碰数据库、不调用模型），因此可以脱离 Spring 容器直接测，
 * 重点验证三件事：门槛判定、四因子贡献、总分等于各因子之和（可逐项核对）。
 */
class RiskScorerTest {

    private static RiskScorer scorer() {
        return new RiskScorer(new DeviceHealthProperties());
    }

    private static RiskScorer.Metrics metrics(int sampleCount) {
        RiskScorer.Metrics m = new RiskScorer.Metrics();
        m.setDeviceCode("COB-AA-01");
        m.setDeviceName("AA主动对准设备");
        m.setDeviceType("AA");
        m.setSampleCount(sampleCount);
        return m;
    }

    @Test
    @DisplayName("样本不足时不给分，避免被读成很健康")
    void sampleBelowMinReturnsInsufficient() {
        RiskScorer.Metrics m = metrics(5);
        m.setRecentDefectRate(0.5);

        DeviceHealthRisk risk = scorer().score(m);

        assertThat(risk.getRiskScore()).isNull();
        assertThat(risk.getLevel()).isEqualTo("数据不足");
        assertThat(risk.getInsufficientReason()).contains("5").contains("20");
        // 数据不足时不给分，因子列表为空（不是 null），页面据此显示"数据不足"占位
        assertThat(risk.getFactors()).isEmpty();
    }

    @Test
    @DisplayName("四项指标全正常时总分为 0、等级为低")
    void allFactorsZero() {
        RiskScorer.Metrics m = metrics(100);
        m.setBaseCycleSec(10);
        m.setRecentCycleSec(10);
        m.setBaseDefectRate(0.01);
        m.setRecentDefectRate(0.01);
        m.setDowntimeCount(0);
        m.setOpenCheckItems(0);

        DeviceHealthRisk risk = scorer().score(m);

        assertThat(risk.getRiskScore()).isZero();
        assertThat(risk.getLevel()).isEqualTo("低");
        assertThat(risk.getFactors()).hasSize(4);
        assertThat(risk.getFactors()).allMatch(f -> f.getContribution() == 0);
    }

    @Test
    @DisplayName("单因子打满时，贡献值等于权重×100")
    void singleFactorFullContribution() {
        RiskScorer.Metrics m = metrics(100);
        m.setBaseCycleSec(10);
        m.setRecentCycleSec(10);
        // 不良率上升 3 个百分点，正好达到 defectFullDelta=0.03 的满分线
        m.setBaseDefectRate(0.0);
        m.setRecentDefectRate(0.03);

        DeviceHealthRisk risk = scorer().score(m);

        HealthFactor defect = risk.getFactors().get(1);
        assertThat(defect.getName()).isEqualTo("不良率变化");
        assertThat(defect.getContribution()).isEqualTo(30);
        assertThat(risk.getRiskScore()).isEqualTo(30);
        assertThat(risk.getLevel()).isEqualTo("低");
    }

    @Test
    @DisplayName("总分恒等于四项贡献之和，评委可以逐项相加核对")
    void totalEqualsSumOfContributions() {
        RiskScorer.Metrics m = metrics(120);
        m.setBaseCycleSec(10);
        m.setRecentCycleSec(11);
        m.setBaseDefectRate(0.01);
        m.setRecentDefectRate(0.025);
        m.setDowntimeCount(6);
        m.setDowntimeMinutes(240);
        m.setOpenCheckItems(2);

        DeviceHealthRisk risk = scorer().score(m);

        int sum = risk.getFactors().stream().mapToInt(HealthFactor::getContribution).sum();
        assertThat(risk.getRiskScore()).isEqualTo(sum);
        // 节拍 0.5×30=15 / 不良 0.5×30=15 / 停机 (6+240/120)/15=0.53×25≈13 / 点检 2/5×15=6
        assertThat(risk.getRiskScore()).isEqualTo(15 + 15 + 13 + 6);
        assertThat(risk.getLevel()).isEqualTo("中");
    }

    @Test
    @DisplayName("四项全满时上限 100，不会溢出")
    void totalIsClampedToHundred() {
        RiskScorer.Metrics m = metrics(100);
        m.setBaseCycleSec(10);
        m.setRecentCycleSec(20);
        m.setBaseDefectRate(0.0);
        m.setRecentDefectRate(0.5);
        m.setDowntimeCount(40);
        m.setDowntimeMinutes(600);
        m.setOpenCheckItems(9);

        DeviceHealthRisk risk = scorer().score(m);

        assertThat(risk.getRiskScore()).isEqualTo(100);
        assertThat(risk.getLevel()).isEqualTo("高");
    }

    @Test
    @DisplayName("没有节拍与检测样本时不报错，对应因子记 0")
    void missingSamplesScoreZero() {
        RiskScorer.Metrics m = metrics(100);
        m.setBaseCycleSec(0);
        m.setRecentCycleSec(0);
        // baseDefectRate / recentDefectRate 默认 -1，表示窗口内没有检测样本
        m.setDowntimeCount(3);
        m.setOpenCheckItems(1);

        DeviceHealthRisk risk = scorer().score(m);

        assertThat(risk.getFactors().get(0).getValue()).isEqualTo("无节拍样本");
        assertThat(risk.getFactors().get(0).getContribution()).isZero();
        assertThat(risk.getFactors().get(1).getValue()).isEqualTo("无检测样本");
        assertThat(risk.getFactors().get(1).getContribution()).isZero();
        assertThat(risk.getRiskScore()).isEqualTo(5 + 3);
    }

    @Test
    @DisplayName("70 分及以上判高危，40 分及以上判中危")
    void levelThresholds() {
        RiskScorer s = scorer();

        RiskScorer.Metrics high = metrics(100);
        high.setBaseDefectRate(0.0);
        high.setRecentDefectRate(0.03);   // 30
        high.setDowntimeCount(15);        // 25
        high.setOpenCheckItems(5);        // 15
        assertThat(s.score(high).getRiskScore()).isEqualTo(70);
        assertThat(s.score(high).getLevel()).isEqualTo("高");

        RiskScorer.Metrics mid = metrics(100);
        mid.setBaseDefectRate(0.0);
        mid.setRecentDefectRate(0.03);    // 30
        mid.setOpenCheckItems(3);         // 9
        assertThat(s.score(mid).getRiskScore()).isEqualTo(39);
        assertThat(s.score(mid).getLevel()).isEqualTo("低");

        RiskScorer.Metrics mid2 = metrics(100);
        mid2.setBaseDefectRate(0.0);
        mid2.setRecentDefectRate(0.03);   // 30
        mid2.setOpenCheckItems(4);        // 12
        assertThat(s.score(mid2).getRiskScore()).isEqualTo(42);
        assertThat(s.score(mid2).getLevel()).isEqualTo("中");
    }
}
