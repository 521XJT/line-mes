package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 告警消息 */
@Data
@TableName("sys_alarm")
public class SysAlarm {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String alarmType;
    private String alarmLevel;
    private String title;
    private String content;
    private String bizType;
    private String bizNo;
    private String receiverRole;
    private String status;
    private LocalDateTime createTime;
    private String handleBy;
    private LocalDateTime handleTime;
    private String handleRemark;
}
