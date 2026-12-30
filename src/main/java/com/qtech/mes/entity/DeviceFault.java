package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 设备故障报修 */
@Data
@TableName("device_fault")
public class DeviceFault {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String faultNo;
    private String deviceCode;
    private String deviceName;
    private String faultType;
    private String faultLevel;
    private String faultDesc;
    private LocalDateTime faultTime;
    private String reporter;
    private String engineer;
    private String handleDesc;
    private LocalDateTime recoverTime;
    private Integer downMinutes;
    /** OPEN 待处理 / HANDLING 处理中 / CLOSED 已恢复 */
    private String status;
    private String remark;
}
