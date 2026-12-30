package com.qtech.mes.dto;

import lombok.Data;

/** 换线校验请求 */
@Data
public class LineChangeRequest {

    private String woNo;
    private String lineCode;
    private String lastProductCode;
    /** 操作员在设备上实际加载的程序版本 */
    private String programVersion;
    private String remark;
}
