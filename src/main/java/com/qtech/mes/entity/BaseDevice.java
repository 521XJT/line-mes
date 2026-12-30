package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/** 设备台账 */
@Data
@TableName("base_device")
public class BaseDevice {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceCode;
    private String deviceName;
    private String deviceType;
    private String model;
    private String lineCode;
    private String station;
    private Integer checkCycleDays;
    private Integer maintainCycleDays;
    private String owner;
    /** RUNNING / STOP / FAULT / MAINTAIN */
    private String status;
    private LocalDate purchaseDate;
    private String remark;
}
