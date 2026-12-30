package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** SPC 关键工艺参数定义：焊线温度/拉力、等离子水滴角、AA CPS 分数… */
@Data
@TableName("base_spc_param")
public class BaseSpcParam {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String paramCode;
    private String paramName;
    private String processCode;
    private String deviceType;
    private String unit;
    private BigDecimal targetValue;
    private BigDecimal usl;
    private BigDecimal lsl;
    private Integer sampleSize;
    private String description;
}
