package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 换线校验记录：料号 + 程序 + 飞达 三者一致才放行（对标 Fusion 防错） */
@Data
@TableName("prod_line_change")
public class ProdLineChange {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String lineCode;
    private String lastProductCode;
    private String newProductCode;
    private String programVersion;
    private String materialCheck;
    private String programCheck;
    private String feederCheck;
    private String result;
    private String failReason;
    private Integer costMinutes;
    private String operator;
    private LocalDateTime checkTime;
    private String remark;
}
