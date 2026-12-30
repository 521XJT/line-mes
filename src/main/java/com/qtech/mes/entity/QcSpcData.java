package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** SPC 过程数据点 */
@Data
@TableName("qc_spc_data")
public class QcSpcData {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String sn;
    private String processCode;
    private String deviceCode;
    private String paramCode;
    private String paramName;
    private BigDecimal paramValue;
    private BigDecimal targetValue;
    private BigDecimal usl;
    private BigDecimal lsl;
    /** MANUAL 人工填报 / DEVICE 设备采集 */
    private String dataSource;
    private LocalDateTime sampleTime;
    private String operator;
    private String remark;
}
