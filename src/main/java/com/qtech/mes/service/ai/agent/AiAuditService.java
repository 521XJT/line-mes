package com.qtech.mes.service.ai.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtech.mes.entity.AiToolAudit;
import com.qtech.mes.mapper.AiToolAuditMapper;
import com.qtech.mes.security.LoginUser;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能体审计：所有能力调用（放行、拦截、待确认、确认执行）都写 ai_tool_audit。
 * 审计失败不影响主流程，但会打日志，避免"查不到"变成"没发生过"。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAuditService {

    private final AiToolAuditMapper auditMapper;
    private final ObjectMapper objectMapper;

    public void record(AiAuditEntry e) {
        try {
            LoginUser user = UserContext.get();
            AiToolAudit row = new AiToolAudit();
            row.setEntry(e.getEntry());
            row.setQuestion(trim(e.getQuestion(), 500));
            row.setCapability(e.getCapability());
            row.setCapabilityLabel(e.getCapabilityLabel());
            row.setLevelCode(e.getLevelCode());
            row.setArguments(trim(toJson(e.getArgs()), 1000));
            row.setAllowed(e.isAllowed() ? 1 : 0);
            row.setConfirmRequired(e.isConfirmRequired() ? 1 : 0);
            row.setConfirmed(e.isConfirmed() ? 1 : 0);
            row.setDenyReason(trim(e.getDenyReason(), 300));
            row.setSuccess(e.isSuccess() ? 1 : 0);
            row.setResultRows(e.getResultRows());
            row.setGrounded(e.getGrounded() == null ? null : (e.getGrounded() ? 1 : 0));
            row.setCostMs((int) Math.min(Integer.MAX_VALUE, e.getCostMs()));
            row.setCreateTime(LocalDateTime.now());
            if (user != null) {
                row.setUsername(user.getUsername());
                row.setRealName(user.getRealName());
                row.setRoleCode(user.getRoleCode());
            }
            auditMapper.insert(row);
        } catch (Exception ex) {
            log.warn("[AI审计] 写入失败: {}", ex.getMessage());
        }
    }

    /** 管理端审计列表（最近 N 条） */
    public List<Map<String, Object>> recent(int limit) {
        List<AiToolAudit> rows = auditMapper.selectList(new LambdaQueryWrapper<AiToolAudit>()
                .orderByDesc(AiToolAudit::getId)
                .last("limit " + Math.max(1, Math.min(limit, 100))));
        List<Map<String, Object>> list = new ArrayList<>();
        for (AiToolAudit r : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", r.getId());
            item.put("time", r.getCreateTime());
            item.put("user", r.getRealName() == null ? r.getUsername() : r.getRealName());
            item.put("role", AiCapabilityRegistry.roleText(r.getRoleCode()));
            item.put("entry", r.getEntry());
            item.put("question", r.getQuestion());
            item.put("capability", r.getCapability());
            item.put("label", r.getCapabilityLabel());
            item.put("level", r.getLevelCode());
            item.put("allowed", r.getAllowed() != null && r.getAllowed() == 1);
            item.put("confirmRequired", r.getConfirmRequired() != null && r.getConfirmRequired() == 1);
            item.put("confirmed", r.getConfirmed() != null && r.getConfirmed() == 1);
            item.put("success", r.getSuccess() != null && r.getSuccess() == 1);
            item.put("denyReason", r.getDenyReason());
            item.put("rows", r.getResultRows());
            item.put("grounded", r.getGrounded());
            item.put("costMs", r.getCostMs());
            list.add(item);
        }
        return list;
    }

    /** 审计统计（答辩现场用来说明"每一次调用都有记录"） */
    public Map<String, Object> stats() {
        Map<String, Object> map = new LinkedHashMap<>();
        long total = auditMapper.selectCount(null);
        long denied = auditMapper.selectCount(new LambdaQueryWrapper<AiToolAudit>()
                .eq(AiToolAudit::getAllowed, 0));
        long confirmed = auditMapper.selectCount(new LambdaQueryWrapper<AiToolAudit>()
                .eq(AiToolAudit::getConfirmed, 1));
        map.put("total", total);
        map.put("denied", denied);
        map.put("confirmed", confirmed);
        return map;
    }

    private String toJson(Object data) {
        if (data == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            return String.valueOf(data);
        }
    }

    private String trim(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
