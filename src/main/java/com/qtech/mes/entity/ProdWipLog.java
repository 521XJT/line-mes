package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 过站记录：(sn, process_code) 唯一，数据库层面拒绝重复过站 */
@Data
@TableName("prod_wip_log")
public class ProdWipLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String sn;
    private String woNo;
    private String processCode;
    private String processName;
    private Integer seqNo;
    private String result;
    private String deviceCode;
    private String operator;
    private LocalDateTime inTime;
    private LocalDateTime outTime;
    private Integer durationSec;
    private String remark;

    @TableField(exist = false)
    private String deviceName;
}
