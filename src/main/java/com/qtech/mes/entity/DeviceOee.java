package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** OEE 设备综合效率：稼动率 × 性能 × 良率 */
@Data
@TableName("device_oee")
public class DeviceOee {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceCode;
    private String deviceName;
    private LocalDate statDate;
    private String shift;
    private Integer planMinutes;
    private Integer runMinutes;
    private Integer downMinutes;
    private BigDecimal idealCycleTime;
    private Integer totalQty;
    private Integer goodQty;
    private BigDecimal availability;
    private BigDecimal performance;
    private BigDecimal quality;
    private BigDecimal oee;
    private String remark;
}
