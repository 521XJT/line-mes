package com.qtech.mes.dto;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/** 确认执行后的结果：动作、是否成功、可读结论、原始返回 */
@Data
public class AiConfirmResult {

    private String capability;
    private String label;
    private Boolean success;
    private String message;
    private String reply;
    private Map<String, Object> data = new LinkedHashMap<>();
    private Long costMs;
}
