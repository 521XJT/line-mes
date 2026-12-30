package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 在制品表：一条记录 = 一个产品二维码（SN），是全程追溯的核心。
 */
@Data
@TableName("prod_wip")
public class ProdWip {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String sn;
    private String woNo;
    private String productCode;
    /** 当前应经过的工序 */
    private String currentProcessCode;
    private Integer currentSeqNo;
    private String nextProcessCode;
    private Integer finishStep;
    private Integer totalStep;
    private String status;
    private String lineCode;
    private Integer holdFlag;
    @Version
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private String currentProcessName;
    @TableField(exist = false)
    private String productName;
}
