package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 物料档案 */
@Data
@TableName("base_material")
public class BaseMaterial {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String materialCode;
    private String materialName;
    private String spec;
    private String unit;
    /** SENSOR/LENS/PCBA/ADHESIVE/WIRE/SOLDER/PACKAGING/ELECTRONIC */
    private String materialType;
    private String supplier;
    private BigDecimal stockQty;
    private BigDecimal safetyStock;
    private String shelfLife;
    private Integer status;
    private LocalDateTime createTime;
}
