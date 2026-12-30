package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 保养计划/记录：月清过滤器、半年加润滑油等 */
@Data
@TableName("device_maintain")
public class DeviceMaintain {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceCode;
    private String deviceName;
    /** MONTHLY / QUARTERLY / HALF_YEAR */
    private String maintainType;
    private LocalDate planDate;
    private LocalDateTime actualDate;
    private String items;
    private String maintainer;
    private String status;
    private BigDecimal cost;
    private String remark;
}
