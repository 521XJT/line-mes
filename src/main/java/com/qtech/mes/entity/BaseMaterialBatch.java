package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 物料批次：批次追溯的起点，可反查被哪些工单/产品使用 */
@Data
@TableName("base_material_batch")
public class BaseMaterialBatch {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    private String materialCode;
    private String materialName;
    private BigDecimal qty;
    private String supplier;
    private LocalDateTime receiveTime;
    private LocalDateTime expireTime;
    private Integer status;
    private String remark;
}
