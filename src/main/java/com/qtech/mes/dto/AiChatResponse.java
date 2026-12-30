package com.qtech.mes.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** AI 对话返回 */
@Data
public class AiChatResponse {

    private String reply;
    private String providerCode;
    private String providerName;
    private String model;
    /** 实际执行的数据查询 */
    private List<AiToolCall> toolCalls = new ArrayList<>();
    private Long elapsedMs;
    private Integer promptTokens;
    private Integer completionTokens;
    /** 离线模式 / 在线模型 */
    private Boolean offline;
    private String notice;

    // ------------------------------------------------ 受控智能体新增字段 --
    /** 执行轨迹：意图识别 → 权限校验 → 取数 → 生成 → 数字校验，每步带耗时 */
    private List<Stage> stages = new ArrayList<>();
    /** 需要用户确认后才执行的写操作 */
    private List<AiPendingConfirm> pendingConfirms = new ArrayList<>();
    /** 基于本次工具结果生成的结构化可视化（图表 / 表格 / 指标卡） */
    private List<java.util.Map<String, Object>> visuals = new ArrayList<>();
    /** 证据链：本次回答依据的业务查询、样本量、时间窗口、数据新鲜度与口径说明 */
    private List<java.util.Map<String, Object>> evidence = new ArrayList<>();
    /** 回答里的数字是否都能在取数结果中找到 */
    private Boolean grounded;
    /** 对不上的数字（grounded=false 时给出，最多 5 个） */
    private List<String> ungrounded = new ArrayList<>();
    /** 当前登录角色与该角色可见能力数 */
    private String roleCode;
    private String roleName;
    private Integer capabilityCount;
    /** 被提示词防线拦截时的类型：PROMPT_INJECTION / DESTRUCTIVE */
    private String guard;

    @Data
    public static class Stage {
        private String name;
        private String detail;
        private Long costMs;
        private Boolean ok;

        public Stage() {
        }

        public Stage(String name, String detail, Long costMs, Boolean ok) {
            this.name = name;
            this.detail = detail;
            this.costMs = costMs;
            this.ok = ok;
        }
    }
}
