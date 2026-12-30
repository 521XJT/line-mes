package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 助手模型服务配置。
 *
 * 说明：市面上主流大模型（DeepSeek、通义千问、智谱、硅基流动、月之暗面、Ollama）
 * 都提供 OpenAI 兼容的 /chat/completions 接口，因此这里用统一模型描述，
 * 只要填 base_url + 模型名就能接入，无需为每家写一套代码。
 */
@Data
@TableName("sys_ai_provider")
public class SysAiProvider {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** 服务编码，如 deepseek / dashscope / siliconflow / zhipu / ollama / local */
    private String providerCode;
    private String providerName;
    /** 厂商名称 */
    private String vendor;
    private String baseUrl;
    private String chatPath;
    /** 接口密钥：不返回给前端，只回传是否已配置 */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String apiKey;
    /** 可选模型，逗号分隔 */
    private String models;
    private String defaultModel;
    /** 是否有免费额度：1 是 */
    private Integer freeFlag;
    /** 是否需要密钥：0 表示本地/内置，无需密钥 */
    private Integer needKey;
    /** 是否为本地内置能力（离线知识库） */
    private Integer localFlag;
    private Integer enabled;
    private Integer sortNo;
    private String remark;

    @TableField(exist = false)
    private Boolean keyConfigured;
    @TableField(exist = false)
    private String keyHint;

    public List<String> modelList() {
        List<String> list = new ArrayList<>();
        if (models != null) {
            for (String m : models.split(",")) {
                if (!m.isBlank()) {
                    list.add(m.trim());
                }
            }
        }
        return list;
    }
}
