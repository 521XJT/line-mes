package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/** 工序档案：SMT → COB → AA → 检测 → 包装 的标准工序路线 */
@Data
@TableName("base_process")
public class BaseProcess {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String processCode;
    private String processName;
    private Integer seqNo;
    /** SMT / COB / AA / TEST / PACK */
    private String stage;
    private BigDecimal stdCycleTime;
    private String deviceType;
    private Integer needInspect;
    private Integer needDevice;
    /** 工序时效（分钟），如等离子清洗后 4 小时内必须流转 */
    private Integer timeLimitMin;
    private String description;
}
