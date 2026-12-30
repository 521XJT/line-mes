package com.qtech.mes.service.ai;

import com.qtech.mes.config.AiProperties;
import com.qtech.mes.entity.SysAiProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * 模型服务密钥解析：数据库 > 本地密钥文件 > 配置文件 > 环境变量。
 * 数据库与配置文件里都不建议长期存放密钥，生产环境请用密钥文件或环境变量。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiKeyResolver {

    private final AiProperties properties;
    private volatile Map<String, String> fileKeys;

    /** 解析某个服务可用的密钥，取不到返回 null */
    public String resolve(SysAiProvider provider) {
        if (provider == null) {
            return null;
        }
        String code = provider.getProviderCode();
        if (notBlank(provider.getApiKey())) {
            return provider.getApiKey().trim();
        }
        String fromFile = fileKeys().get(code + ".api-key");
        if (notBlank(fromFile)) {
            return fromFile.trim();
        }
        String fromConfig = properties.getKeys().get(code);
        if (notBlank(fromConfig)) {
            return fromConfig.trim();
        }
        String envName = code.toUpperCase().replace('-', '_') + "_API_KEY";
        String fromEnv = System.getenv(envName);
        if (notBlank(fromEnv)) {
            return fromEnv.trim();
        }
        return null;
    }

    public boolean configured(SysAiProvider provider) {
        if (provider != null && provider.getNeedKey() != null && provider.getNeedKey() == 0) {
            return true;
        }
        return notBlank(resolve(provider));
    }

    /** 只回显尾部 4 位，避免密钥泄露到前端 */
    public String hint(SysAiProvider provider) {
        String key = resolve(provider);
        if (!notBlank(key)) {
            return null;
        }
        return key.length() <= 8 ? "****" : "****" + key.substring(key.length() - 4);
    }

    private Map<String, String> fileKeys() {
        if (fileKeys == null) {
            synchronized (this) {
                if (fileKeys == null) {
                    fileKeys = loadSecretFile();
                }
            }
        }
        return fileKeys;
    }

    private Map<String, String> loadSecretFile() {
        Map<String, String> map = new LinkedHashMap<>();
        String path = properties.getSecretFile();
        if (!notBlank(path)) {
            return map;
        }
        Path file = Path.of(path);
        if (!Files.exists(file)) {
            log.info("未找到 AI 密钥文件 {}（如需在线模型，请在该文件里配置 xxx.api-key=...）", file.toAbsolutePath());
            return map;
        }
        try (InputStream in = Files.newInputStream(file)) {
            Properties props = new Properties();
            props.load(in);
            props.forEach((k, v) -> map.put(String.valueOf(k).trim(), String.valueOf(v).trim()));
            log.info("已加载 AI 密钥文件 {}，共 {} 项", file.toAbsolutePath(), map.size());
        } catch (Exception e) {
            log.warn("读取 AI 密钥文件失败: {}", e.getMessage());
        }
        return map;
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
