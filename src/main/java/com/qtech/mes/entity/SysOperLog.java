package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 操作日志：谁在什么时间做了什么，审计与追溯用。 */
@Data
@TableName("sys_oper_log")
public class SysOperLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String module;
    private String action;
    private String bizNo;
    private String operator;
    private String ip;
    private String params;
    private Integer resultCode;
    private Long costMs;
    private LocalDateTime createTime;
}
