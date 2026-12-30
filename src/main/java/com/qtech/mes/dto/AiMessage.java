package com.qtech.mes.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 对话消息 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMessage {

    /** system / user / assistant / tool */
    private String role;
    private String content;
}
