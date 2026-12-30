package com.qtech.mes.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 上料扫码请求 */
@Data
public class MaterialFeedRequest {

    private String woNo;
    private String materialCode;
    private String materialBatch;
    private BigDecimal reelQty;
    private String slotNo;
    private String deviceCode;
    private String processCode;
    private String sn;
    private String remark;
}
