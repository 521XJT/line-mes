package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 不良记录 + 5Why 闭环 */
@Data
@TableName("qc_defect")
public class QcDefect {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String defectNo;
    private String woNo;
    private String sn;
    private String productCode;
    private String processCode;
    private String deviceCode;
    private String defectCode;
    private String defectName;
    private Integer defectQty;
    private String defectDesc;
    private String imageUrl;
    private String discoverer;
    private LocalDateTime discoverTime;
    private String handleStatus;
    private String handleType;
    private String rootCause;
    private String why1;
    private String why2;
    private String why3;
    private String why4;
    private String why5;
    private String countermeasure;
    private String owner;
    private LocalDateTime dueDate;
    private String verifyResult;
    private LocalDateTime closeTime;
    private Integer costMinutes;
}
