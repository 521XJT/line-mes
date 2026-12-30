package com.qtech.mes.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 等待用户确认的写操作。前端据此渲染"确认执行 / 取消"卡片。
 * 令牌一次性、10 分钟过期、绑定当前用户。
 */
@Data
public class AiPendingConfirm {

    private String token;
    private String capability;
    private String label;
    private String level;
    private String levelText;
    private String summary;
    private Map<String, Object> args = new LinkedHashMap<>();
    private Integer expiresIn;
}
