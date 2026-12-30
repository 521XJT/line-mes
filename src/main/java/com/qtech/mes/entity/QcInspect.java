package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 检测记录：SPI / AOI / X-Ray / 三次元 / 终检 */
@Data
@TableName("qc_inspect")
public class QcInspect {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String sn;
    private String productCode;
    private String processCode;
    /** SPI / AOI / XRAY / FIRST_ARTICLE / PATROL / FINAL */
    private String inspectType;
    private String deviceCode;
    private Integer sampleQty;
    private Integer defectQty;
    private String result;
    private String defectCode;
    private String defectDesc;
    /** 检测明细数据（锡膏体积/贴装偏移等），JSON 字符串 */
    private String dataJson;
    private String inspector;
    private LocalDateTime inspectTime;
    private String remark;
}
