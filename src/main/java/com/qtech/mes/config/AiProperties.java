package com.qtech.mes.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * AI 助手配置（application.yml 中的 mes.ai.*）。
 *
 * 密钥解析优先级：数据库里填写的 > 本地密钥文件 > 这里的 keys > 环境变量 <CODE>_API_KEY。
 * 把密钥放在"本地密钥文件/环境变量"里，可以避免密钥被提交到代码仓库。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mes.ai")
public class AiProperties {

    /** 是否启用 AI 助手 */
    private boolean enabled = true;
    /** 默认模型服务编码 */
    private String defaultProvider = "local";
    /** 默认模型（留空则用服务自身配置的默认模型） */
    private String defaultModel;
    /** 单次请求超时（秒） */
    private int timeoutSeconds = 60;
    /** 工具调用最大轮数，避免模型反复调用工具 */
    private int maxToolRounds = 4;
    /** 带给模型的历史消息条数 */
    private int historyLimit = 12;
    /** 本地密钥文件（properties 格式，如 dashscope.api-key=sk-xxx） */
    private String secretFile = "config/ai-secrets.properties";
    /** 直接写在配置里的密钥（推荐改用密钥文件或环境变量） */
    private Map<String, String> keys = new LinkedHashMap<>();
}
