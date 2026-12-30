package com.qtech.mes.service.ai.agent;

import lombok.Data;

import java.util.List;

/**
 * 智能体的一项能力（= 一个大模型可调用的工具）的元数据。
 *
 * 这里是"权限"的唯一来源：等级决定风险，roles 决定谁能用，confirm 决定要不要二次确认，
 * slots 是必填槽位（缺参时先反问，不猜）。模型只能看到当前角色可见的能力。
 */
@Data
public class AiCapability {

    /** L1 只读查询：不改数据，任何登录角色按 roles 放行 */
    public static final String QUERY = "L1";
    /** L2 业务操作：会改数据，必须二次确认并落审计 */
    public static final String OPERATE = "L2";
    /** L3 系统管理：配置类高危操作，仅管理员 */
    public static final String ADMIN = "L3";

    private final String code;
    private final String label;
    private final String level;
    private final List<String> roles;
    private final boolean confirm;
    private final List<String> slots;
    private final String hint;

    public boolean isWrite() {
        return !QUERY.equals(level);
    }
}
