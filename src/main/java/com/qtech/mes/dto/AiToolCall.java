package com.qtech.mes.dto;

import lombok.Data;

/** 助手执行过的数据查询（前端会以小标签展示，保证"回答有据可查"） */
@Data
public class AiToolCall {

    private String name;
    private String label;
    private String arguments;
    private String summary;
    private Long costMs;
    private Boolean success;
}
