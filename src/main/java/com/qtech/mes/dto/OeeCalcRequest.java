package com.qtech.mes.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** OEE 计算请求 */
@Data
public class OeeCalcRequest {

    private String deviceCode;
    private LocalDate statDate;
    private String shift;
    private Integer planMinutes;
    private Integer downMinutes;
    /** 理论节拍（秒/件） */
    private BigDecimal idealCycleTime;
    private Integer totalQty;
    private Integer goodQty;
}
