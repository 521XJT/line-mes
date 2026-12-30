package com.qtech.mes.dto;

import lombok.Data;

/** 用户点击"确认执行"时提交的令牌 */
@Data
public class AiConfirmRequest {

    private String token;
}
