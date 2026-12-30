package com.qtech.mes.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtech.mes.common.BizException;
import com.qtech.mes.config.AiProperties;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI 兼容协议的模型调用客户端。
 *
 * DeepSeek、通义千问（DashScope 兼容模式）、智谱 GLM、硅基流动、月之暗面、Ollama
 * 都实现了 /chat/completions 接口，因此只需配置 base_url + 模型名即可接入，
 * 用 JDK 自带的 HttpClient 实现，不引入任何第三方依赖（保持工程可离线构建）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenAiCompatibleClient {

    private final ObjectMapper objectMapper;
    private final AiProperties properties;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Data
    public static class ToolCallRequest {
        private String id;
        private String name;
        private String arguments;
    }

    @Data
    public static class Result {
        private String content;
        private List<ToolCallRequest> toolCalls = new ArrayList<>();
        private Integer promptTokens;
        private Integer completionTokens;
    }

    public Result chat(String baseUrl, String chatPath, String apiKey, String model,
                       List<Map<String, Object>> messages, List<Map<String, Object>> tools) {
        String url = joinUrl(baseUrl, chatPath);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("temperature", 0.3);
        body.put("stream", false);
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", "auto");
        }
        String payload;
        try {
            payload = objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new BizException("构造模型请求失败：" + e.getMessage());
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey.trim());
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.ConnectException | java.net.UnknownHostException e) {
            throw new BizException("无法连接模型服务（网络不可达）：" + url
                    + "。请检查网络与 base_url，或先切换到『本地知识问答』（无需联网）。");
        } catch (java.net.http.HttpTimeoutException e) {
            throw new BizException("模型服务响应超时，请稍后重试或换一个更快的模型。");
        } catch (Exception e) {
            throw new BizException("调用模型服务失败：" + e.getMessage());
        }

        if (response.statusCode() != 200) {
            throw new BizException("模型服务返回 HTTP " + response.statusCode() + "：" + truncate(response.body(), 300));
        }
        return parse(response.body());
    }

    private Result parse(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                String err = root.path("error").path("message").asText(null);
                throw new BizException(err == null ? "模型服务返回内容异常" : "模型服务错误：" + err);
            }
            JsonNode message = choices.get(0).path("message");
            Result result = new Result();
            JsonNode contentNode = message.path("content");
            if (contentNode.isTextual()) {
                result.setContent(contentNode.asText());
            } else if (contentNode.isArray()) {
                StringBuilder sb = new StringBuilder();
                contentNode.forEach(n -> sb.append(n.path("text").asText("")));
                result.setContent(sb.toString());
            }
            JsonNode toolCalls = message.path("tool_calls");
            if (toolCalls.isArray()) {
                for (JsonNode tc : toolCalls) {
                    ToolCallRequest call = new ToolCallRequest();
                    call.setId(tc.path("id").asText());
                    call.setName(tc.path("function").path("name").asText());
                    call.setArguments(tc.path("function").path("arguments").asText("{}"));
                    result.getToolCalls().add(call);
                }
            }
            JsonNode usage = root.path("usage");
            if (!usage.isMissingNode()) {
                result.setPromptTokens(usage.path("prompt_tokens").asInt(0));
                result.setCompletionTokens(usage.path("completion_tokens").asInt(0));
            }
            return result;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            log.warn("解析模型返回失败: {}", truncate(body, 200));
            throw new BizException("解析模型返回失败：" + e.getMessage());
        }
    }

    private String joinUrl(String baseUrl, String path) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String p = path == null || path.isBlank() ? "/chat/completions" : path.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        return base + p;
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
