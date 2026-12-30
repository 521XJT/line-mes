package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 生产工单 */
@Data
@TableName("prod_work_order")
public class ProdWorkOrder {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String productCode;
    private String productName;
    private Integer planQty;
    private Integer doneQty;
    private Integer goodQty;
    private Integer defectQty;
    private Integer scrapQty;
    private String status;
    private String lineCode;
    private String customer;
    private String priority;
    private String programVersion;
    private String kitCheckResult;
    private LocalDateTime kitCheckTime;
    private LocalDateTime planStartTime;
    private LocalDateTime planEndTime;
    private LocalDateTime actualStartTime;
    private LocalDateTime actualEndTime;
    private String createdBy;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 完工进度，便于看板直接展示 */
    @TableField(exist = false)
    private Integer progress;
    /** 实时不良率 */
    @TableField(exist = false)
    private Double defectRate;
}
