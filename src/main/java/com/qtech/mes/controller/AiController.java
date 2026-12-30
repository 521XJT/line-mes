package com.qtech.mes.controller;

import com.qtech.mes.common.R;
import com.qtech.mes.dto.AiChatRequest;
import com.qtech.mes.dto.AiConfirmRequest;
import com.qtech.mes.dto.AiConfirmResult;
import com.qtech.mes.dto.AiChatResponse;
import com.qtech.mes.entity.SysAiProvider;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.ai.AiChatService;
import com.qtech.mes.service.ai.AiKnowledgeBase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 助手接口。
 *
 * 对话本身所有登录用户都可用；模型服务的密钥配置只允许管理员操作。
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiChatService aiChatService;
    private final AiKnowledgeBase knowledgeBase;

    /** 前端初始化：拿到可用模型列表、默认模型、助手能查的数据清单 */
    @GetMapping("/config")
    public R<Map<String, Object>> config() {
        return R.ok(aiChatService.config());
    }

    /** 对话（支持工具调用与离线知识问答） */
    @PostMapping("/chat")
    public R<AiChatResponse> chat(@RequestBody AiChatRequest req) {
        return R.ok(aiChatService.chat(req));
    }

    /** 确认执行一次写操作：令牌一次性、10 分钟有效、只能由签发人确认 */
    @PostMapping("/confirm")
    public R<AiConfirmResult> confirm(@RequestBody AiConfirmRequest req) {
        return R.ok(aiChatService.confirm(req == null ? null : req.getToken()));
    }

    /** 今日简报：规则引擎找事实，前端渲染成卡片；带每条的下一步动作 */
    @GetMapping("/briefing")
    public R<Map<String, Object>> briefing() {
        return R.ok(aiChatService.briefing());
    }

    /** 当前角色可用的能力清单（L1 查询 / L2 操作） */
    @GetMapping("/capabilities")
    public R<Map<String, Object>> capabilities() {
        return R.ok(aiChatService.capabilities());
    }

    /** 智能体调用审计（管理员） */
    @GetMapping("/audit")
    @RequireRoles("ADMIN")
    public R<Map<String, Object>> audit(@RequestParam(defaultValue = "50") int limit) {
        return R.ok(aiChatService.auditRecent(Math.max(1, Math.min(limit, 200))));
    }

    /** 模型服务清单（管理员，可看到密钥是否已配置） */
    @GetMapping("/providers")
    @RequireRoles("ADMIN")
    public R<List<SysAiProvider>> providers() {
        return R.ok(aiChatService.allProviders());
    }

    /** 保存模型服务设置：密钥、启停、默认模型、接口地址 */
    @PostMapping("/providers/{id}")
    @RequireRoles("ADMIN")
    public R<SysAiProvider> update(@PathVariable Long id, @RequestBody SysAiProvider req) {
        return R.ok("保存成功", aiChatService.updateProvider(id, req));
    }

    /** 清除某个服务的密钥 */
    @PostMapping("/providers/{id}/clear-key")
    @RequireRoles("ADMIN")
    public R<SysAiProvider> clearKey(@PathVariable Long id) {
        return R.ok("密钥已清除", aiChatService.clearKey(id));
    }

    /** 连通性测试 */
    @PostMapping("/test")
    @RequireRoles("ADMIN")
    public R<Map<String, Object>> test(@RequestParam String providerCode) {
        return R.ok(aiChatService.test(providerCode));
    }

    /** 知识库检索（助手离线模式的底层能力，也可单独调用） */
    @GetMapping("/knowledge")
    public R<List<Map<String, Object>>> knowledge(@RequestParam String query,
                                                  @RequestParam(defaultValue = "3") int limit) {
        List<Map<String, Object>> list = knowledgeBase.search(query, Math.max(1, Math.min(limit, 10)))
                .stream().map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("title", e.getTitle());
                    item.put("category", e.getCategory());
                    item.put("content", e.getContent());
                    item.put("score", e.getScore());
                    return item;
                }).toList();
        return R.ok(list);
    }
}
