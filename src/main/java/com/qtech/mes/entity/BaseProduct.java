package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 产品档案：摄像头模组产品 */
@Data
@TableName("base_product")
public class BaseProduct {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String productCode;
    private String productName;
    private String model;
    private String pixel;
    /** 技术等级：A 类（AA 制程）/ B 类 */
    private String techLevel;
    private String description;
    private Integer status;
    private LocalDateTime createTime;
}
