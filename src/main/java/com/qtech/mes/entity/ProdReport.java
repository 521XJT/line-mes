package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 生产报工记录 */
@Data
@TableName("prod_report")
public class ProdReport {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String productCode;
    private String processCode;
    private String sn;
    /** 首件 / 巡检 / 完工报工 */
    private String reportType;
    private Integer goodQty;
    private Integer defectQty;
    private Integer scrapQty;
    private String operator;
    private String deviceCode;
    private String shift;
    private LocalDateTime reportTime;
    private String remark;
}
