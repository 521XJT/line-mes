package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 设备点检记录 */
@Data
@TableName("device_check")
public class DeviceCheck {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceCode;
    private String deviceName;
    /** DAILY 日点检 / WEEKLY 周点检 */
    private String checkType;
    private LocalDate planDate;
    private LocalDateTime checkDate;
    private String checkItems;
    private String result;
    private String abnormalDesc;
    private String checker;
    private String status;
    private String remark;
}
