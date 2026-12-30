package com.qtech.mes.service.ai.agent;

import com.qtech.mes.common.MesConst;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 行业能力模板测试：校验能力数量与分级、设备健康权限边界、写操作二次确认约束、
 * 以及行业模板元数据和异常处置剧本能随配置正常加载。
 */
class AiCapabilityRegistryTest {

    private final AiCapabilityRegistry registry = new AiCapabilityRegistry();

    @Test
    @DisplayName("行业模板加载 18 项能力：14 项查询 + 4 项受控写操作")
    void loadsEighteenCapabilities() {
        List<AiCapability> all = registry.all();
        assertThat(all).hasSize(18);
        assertThat(all.stream().filter(c -> AiCapability.QUERY.equals(c.getLevel())).count()).isEqualTo(14);
        assertThat(all.stream().filter(c -> AiCapability.OPERATE.equals(c.getLevel())).count()).isEqualTo(4);
        assertThat(all.stream().map(AiCapability::getCode)).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("设备健康能力仅对管理员、设备工程师、班组长开放")
    void healthCapabilityIsRoleRestricted() {
        AiCapability health = registry.of("query_device_health");
        assertThat(health).isNotNull();
        assertThat(Set.copyOf(health.getRoles())).containsExactlyInAnyOrder(
                MesConst.Role.ADMIN, MesConst.Role.EQUIPMENT_ENGINEER, MesConst.Role.TEAM_LEADER);
        assertThat(registry.allow("query_device_health", MesConst.Role.ADMIN)).isTrue();
        assertThat(registry.allow("query_device_health", MesConst.Role.EQUIPMENT_ENGINEER)).isTrue();
        assertThat(registry.allow("query_device_health", MesConst.Role.TEAM_LEADER)).isTrue();
        assertThat(registry.allow("query_device_health", MesConst.Role.OPERATOR)).isFalse();
        assertThat(registry.allow("query_device_health", MesConst.Role.QC)).isFalse();
        assertThat(registry.visible(MesConst.Role.OPERATOR)).extracting(AiCapability::getCode)
                .doesNotContain("query_device_health");
    }

    @Test
    @DisplayName("L2 写操作全部要求二次确认，L1 查询不要求确认")
    void confirmationFlagsFollowLevel() {
        for (AiCapability c : registry.all()) {
            if (AiCapability.OPERATE.equals(c.getLevel())) {
                assertThat(c.isConfirm()).as(c.getCode() + " 应开启二次确认").isTrue();
            } else if (AiCapability.QUERY.equals(c.getLevel())) {
                assertThat(c.isConfirm()).as(c.getCode() + " 不应要求二次确认").isFalse();
            }
        }
        assertThat(registry.of("create_check_task").isConfirm()).isTrue();
        assertThat(registry.of("create_check_task").getSlots()).contains("deviceCode");
    }

    @Test
    @DisplayName("模板元数据与两套处置剧本可从 YAML 配置加载")
    void templateMetaAndRunbooksLoaded() {
        Map<String, Object> meta = registry.meta();
        assertThat(meta.get("code")).isEqualTo("cob-smt");
        assertThat(meta.get("version")).isEqualTo("2026.12.20");
        Map<String, Object> template = registry.template();
        assertThat(template.get("capabilityCount")).isEqualTo(18);
        List<Map<String, Object>> runbooks = registry.runbooks();
        assertThat(runbooks).hasSize(2);
        assertThat(runbooks).extracting(r -> r.get("id")).containsExactly("device_health", "spc");
        assertThat(runbooks.get(0).get("trigger")).isEqualTo(List.of("query_device_health"));
        assertThat(runbooks.get(1).get("trigger")).isEqualTo(List.of("query_spc"));
    }
}
