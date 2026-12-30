package com.qtech.mes.dto;

import lombok.Data;

/** 过站请求（扫码 + 工序 + 设备 + 判定） */
@Data
public class WipFlowRequest {

    private String sn;
    private String processCode;
    private String deviceCode;
    /** PASS / FAIL */
    private String result;
    /** 判不良时选择的不良现象编码（来自不良字典） */
    private String defectCode;
    private String remark;
}
