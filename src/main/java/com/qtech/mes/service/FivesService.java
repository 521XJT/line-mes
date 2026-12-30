package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.FivesIssue;
import com.qtech.mes.mapper.FivesIssueMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 5S 整改闭环服务（对标工厂现有 5S 整改系统）。
 *
 * 流程：问题上报 → 指派责任人 → 整改提交 → 复查 → 审核（通过/驳回）→ 闭环，
 * 全程留痕并统计逾期情况。
 */
@Service
@RequiredArgsConstructor
public class FivesService {

    private final FivesIssueMapper issueMapper;
    private final AlarmService alarmService;

    @Transactional
    public FivesIssue report(FivesIssue issue) {
        if (issue.getDescription() == null || issue.getDescription().isBlank()) {
            throw new BizException(400, "请填写问题描述");
        }
        issue.setId(null);
        issue.setIssueNo(genIssueNo());
        issue.setReporter(issue.getReporter() == null ? UserContext.operator() : issue.getReporter());
        issue.setReportTime(LocalDateTime.now());
        issue.setStatus(MesConst.Fives.REPORTED);
        if (issue.getDueDate() == null) {
            issue.setDueDate(LocalDateTime.now().plusDays(3));
        }
        issue.setOverdueFlag(0);
        if (issue.getIssueType() == null) {
            issue.setIssueType("SEISO");
        }
        issueMapper.insert(issue);
        return issue;
    }

    private String genIssueNo() {
        String prefix = "5S" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        Long count = issueMapper.selectCount(new LambdaQueryWrapper<FivesIssue>()
                .likeRight(FivesIssue::getIssueNo, prefix));
        return prefix + String.format("%03d", (count == null ? 0 : count) + 1);
    }

    @Transactional
    public FivesIssue assign(Long id, String owner, LocalDateTime dueDate) {
        FivesIssue issue = get(id);
        if (owner == null || owner.isBlank()) {
            throw new BizException(400, "请选择责任人");
        }
        issue.setOwner(owner);
        if (dueDate != null) {
            issue.setDueDate(dueDate);
        }
        issue.setStatus(MesConst.Fives.ASSIGNED);
        issueMapper.updateById(issue);
        return issue;
    }

    @Transactional
    public FivesIssue fix(Long id, String fixDesc, String fixImageUrl) {
        FivesIssue issue = get(id);
        if (!MesConst.Fives.ASSIGNED.equals(issue.getStatus())
                && !MesConst.Fives.REJECTED.equals(issue.getStatus())) {
            throw new BizException("当前状态不允许提交整改: " + issue.getStatus());
        }
        issue.setFixDesc(fixDesc);
        issue.setFixImageUrl(fixImageUrl);
        issue.setFixTime(LocalDateTime.now());
        issue.setStatus(MesConst.Fives.SUBMITTED);
        issueMapper.updateById(issue);
        return issue;
    }

    /** 复查（现场确认整改效果） */
    @Transactional
    public FivesIssue review(Long id) {
        FivesIssue issue = get(id);
        issue.setStatus(MesConst.Fives.REVIEWED);
        issueMapper.updateById(issue);
        return issue;
    }

    /**
     * 审核：PASS 闭环，REJECT 驳回退回整改，DOWNGRADE 降级（如责任归属调整）。
     */
    @Transactional
    public FivesIssue audit(Long id, String result, String remark, Integer score) {
        FivesIssue issue = get(id);
        issue.setAuditor(UserContext.operator());
        issue.setAuditTime(LocalDateTime.now());
        issue.setAuditResult(result);
        issue.setAuditRemark(remark);
        issue.setScore(score);
        if ("PASS".equalsIgnoreCase(result)) {
            issue.setStatus(MesConst.Fives.CLOSED);
        } else if ("DOWNGRADE".equalsIgnoreCase(result)) {
            issue.setStatus(MesConst.Fives.ASSIGNED);
        } else {
            issue.setStatus(MesConst.Fives.REJECTED);
        }
        issueMapper.updateById(issue);
        return issue;
    }

    public FivesIssue get(Long id) {
        FivesIssue issue = issueMapper.selectById(id);
        if (issue == null) {
            throw new BizException(404, "5S 问题单不存在");
        }
        return issue;
    }

    public Page<FivesIssue> page(long pageNum, long pageSize, String status, String owner, String type) {
        return issueMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<FivesIssue>()
                .eq(status != null && !status.isBlank(), FivesIssue::getStatus, status)
                .eq(owner != null && !owner.isBlank(), FivesIssue::getOwner, owner)
                .eq(type != null && !type.isBlank(), FivesIssue::getIssueType, type)
                .orderByDesc(FivesIssue::getReportTime));
    }

    /** 我的待办：按角色区分（责任人看整改，审核人看复查/审核） */
    public List<FivesIssue> todoOf(String realName) {
        return issueMapper.selectList(new LambdaQueryWrapper<FivesIssue>()
                .and(w -> w.eq(FivesIssue::getOwner, realName)
                        .in(FivesIssue::getStatus, MesConst.Fives.ASSIGNED, MesConst.Fives.REJECTED)
                        .or().in(FivesIssue::getStatus, MesConst.Fives.SUBMITTED, MesConst.Fives.REVIEWED))
                .orderByAsc(FivesIssue::getDueDate));
    }

    /** 逾期扫描：超过整改期限未闭环自动告警 */
    @Transactional
    public int overdueScan() {
        List<FivesIssue> issues = issueMapper.selectList(new LambdaQueryWrapper<FivesIssue>()
                .notIn(FivesIssue::getStatus, MesConst.Fives.CLOSED));
        int count = 0;
        for (FivesIssue issue : issues) {
            if (issue.getDueDate() != null && issue.getDueDate().isBefore(LocalDateTime.now())
                    && (issue.getOverdueFlag() == null || issue.getOverdueFlag() == 0)) {
                issue.setOverdueFlag(1);
                issueMapper.updateById(issue);
                alarmService.raise(MesConst.Alarm.TYPE_FIVES_OVERDUE, MesConst.Alarm.LEVEL_MIDDLE,
                        "5S 整改逾期：" + issue.getIssueNo(),
                        issue.getDescription() + "（责任人 " + issue.getOwner() + "）",
                        "FIVES", issue.getIssueNo(), MesConst.Role.TEAM_LEADER);
                count++;
            }
        }
        return count;
    }

    /** 5S 统计 */
    public Map<String, Object> stats(int days) {
        LocalDateTime from = LocalDateTime.now().minusDays(days);
        List<FivesIssue> issues = issueMapper.selectList(new LambdaQueryWrapper<FivesIssue>()
                .ge(FivesIssue::getReportTime, from));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", issues.size());
        result.put("closed", issues.stream().filter(i -> MesConst.Fives.CLOSED.equals(i.getStatus())).count());
        result.put("open", issues.stream().filter(i -> !MesConst.Fives.CLOSED.equals(i.getStatus())).count());
        result.put("overdue", issues.stream().filter(i -> i.getOverdueFlag() != null && i.getOverdueFlag() == 1).count());
        Map<String, Integer> byType = new LinkedHashMap<>();
        Map<String, Integer> byArea = new LinkedHashMap<>();
        double scoreSum = 0;
        int scoreCount = 0;
        for (FivesIssue i : issues) {
            byType.merge(i.getIssueType() == null ? "未分类" : i.getIssueType(), 1, Integer::sum);
            byArea.merge(i.getArea() == null ? "未填写" : i.getArea(), 1, Integer::sum);
            if (i.getScore() != null) {
                scoreSum += i.getScore();
                scoreCount++;
            }
        }
        result.put("byType", byType);
        result.put("byArea", byArea);
        result.put("avgScore", scoreCount == 0 ? 0 : Math.round(scoreSum / scoreCount * 10) / 10.0);
        List<Map<String, Object>> typeList = new ArrayList<>();
        byType.forEach((k, v) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", k);
            m.put("count", v);
            typeList.add(m);
        });
        result.put("typeList", typeList);
        return result;
    }
}
