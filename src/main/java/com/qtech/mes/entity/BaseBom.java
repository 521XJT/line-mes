package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 产品 BOM：物料防错比对的依据 */
@Data
@TableName("base_bom")
public class BaseBom {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String productCode;
    private String materialCode;
    private String materialName;
    private BigDecimal qtyPer;
    private String unit;
    private String processCode;
    private String slotDesc;
}
