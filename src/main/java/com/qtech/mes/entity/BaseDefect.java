package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 不良现象字典：偏移/浮高/溢胶/压伤… */
@Data
@TableName("base_defect")
public class BaseDefect {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String defectCode;
    private String defectName;
    private String processCode;
    private String category;
    private String level;
    private String description;
}
