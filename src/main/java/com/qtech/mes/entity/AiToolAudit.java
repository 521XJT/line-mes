package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 智能体调用审计：每一次能力调用（含被拒绝的）都留一条。
 * 这是"可核查"的底座：谁问的、命中哪个能力、什么等级、放行还是拦截、耗时多少。
 */
@Data
@TableName("ai_tool_audit")
public class AiToolAudit {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String traceId;
    /** chat / offline / briefing / confirm */
    private String entry;
    private String username;
    private String realName;
    private String roleCode;
    private String question;
    private String capability;
    private String capabilityLabel;
    private String levelCode;
    private String arguments;
    private Integer allowed;
    private Integer confirmRequired;
    private Integer confirmed;
    private String denyReason;
    private Integer success;
    private Integer resultRows;
    private Integer grounded;
    private Integer costMs;
    private LocalDateTime createTime;
}
