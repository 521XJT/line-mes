package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 上料扫码记录：防错比对结果留痕，追溯时可查用了哪批物料 */
@Data
@TableName("prod_material_record")
public class ProdMaterialRecord {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String woNo;
    private String sn;
    private String materialCode;
    private String materialName;
    private String materialBatch;
    private BigDecimal reelQty;
    private BigDecimal usedQty;
    private String slotNo;
    private String deviceCode;
    private String processCode;
    private String operator;
    private LocalDateTime feedTime;
    private String checkResult;
    private String checkMsg;
    private String remark;
}
