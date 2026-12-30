package com.qtech.mes.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 5S 问题整改单 */
@Data
@TableName("fives_issue")
public class FivesIssue {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String issueNo;
    private String area;
    private String lineCode;
    /** SEIRI 整理 / SEITON 整顿 / SEISO 清扫 / SEIKETSU 清洁 / SHITSUKE 素养 / SAFETY 安全 */
    private String issueType;
    private String description;
    private String imageUrl;
    private String reporter;
    private LocalDateTime reportTime;
    private String owner;
    private LocalDateTime dueDate;
    private String status;
    private String fixDesc;
    private String fixImageUrl;
    private LocalDateTime fixTime;
    private String auditor;
    private LocalDateTime auditTime;
    private String auditResult;
    private String auditRemark;
    private Integer score;
    private Integer overdueFlag;
}
