package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 产品工艺路线：不同型号可以有不同的工序顺序 */
@Data
@TableName("base_product_route")
public class BaseProductRoute {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String productCode;
    private String processCode;
    private Integer seqNo;
}
