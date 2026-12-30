package com.qtech.mes.service.ai.agent;

import lombok.Data;
import lombok.experimental.Accessors;

import java.util.Map;

/** 一条待落库的智能体审计记录（链式 set，调用点更清楚） */
@Data
@Accessors(chain = true)
public class AiAuditEntry {

    private String entry;
    private String question;
    private String capability;
    private String capabilityLabel;
    private String levelCode;
    private Map<String, Object> args;
    private boolean allowed = true;
    private boolean confirmRequired;
    private boolean confirmed;
    private String denyReason;
    private boolean success = true;
    private Integer resultRows;
    private Boolean grounded;
    private long costMs;

    public static AiAuditEntry of(String entry, String question) {
        return new AiAuditEntry().entry(entry).question(question);
    }

    // 链式 set：字段名即方法名，调用点读起来像一条记录
    public AiAuditEntry entry(String v) {
        this.entry = v;
        return this;
    }

    public AiAuditEntry question(String v) {
        this.question = v;
        return this;
    }

    public AiAuditEntry capability(String v) {
        this.capability = v;
        return this;
    }

    public AiAuditEntry capabilityLabel(String v) {
        this.capabilityLabel = v;
        return this;
    }

    public AiAuditEntry levelCode(String v) {
        this.levelCode = v;
        return this;
    }

    public AiAuditEntry args(Map<String, Object> v) {
        this.args = v;
        return this;
    }

    public AiAuditEntry allowed(boolean v) {
        this.allowed = v;
        return this;
    }

    public AiAuditEntry confirmRequired(boolean v) {
        this.confirmRequired = v;
        return this;
    }

    public AiAuditEntry confirmed(boolean v) {
        this.confirmed = v;
        return this;
    }

    public AiAuditEntry denyReason(String v) {
        this.denyReason = v;
        return this;
    }

    public AiAuditEntry success(boolean v) {
        this.success = v;
        return this;
    }

    public AiAuditEntry resultRows(Integer v) {
        this.resultRows = v;
        return this;
    }

    public AiAuditEntry grounded(Boolean v) {
        this.grounded = v;
        return this;
    }

    public AiAuditEntry costMs(long v) {
        this.costMs = v;
        return this;
    }
}
