package com.qtech.mes.controller;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.FivesIssue;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.security.UserContext;
import com.qtech.mes.service.FivesService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 5S 问题整改闭环接口 */
@RestController
@RequestMapping("/api/fives")
@RequiredArgsConstructor
public class FivesController {

    private final FivesService fivesService;

    @PostMapping
    public R<FivesIssue> report(@RequestBody FivesIssue issue) {
        return R.ok("问题已上报", fivesService.report(issue));
    }

    @GetMapping("/page")
    public R<PageResult<FivesIssue>> page(@RequestParam(defaultValue = "1") long pageNum,
                                          @RequestParam(defaultValue = "10") long pageSize,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String owner,
                                          @RequestParam(required = false) String type) {
        return R.ok(PageResult.of(fivesService.page(pageNum, pageSize, status, owner, type)));
    }

    @GetMapping("/todo")
    public R<List<FivesIssue>> todo() {
        return R.ok(fivesService.todoOf(UserContext.operator()));
    }

    @PostMapping("/{id}/assign")
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<FivesIssue> assign(@PathVariable Long id, @RequestBody AssignBody body) {
        return R.ok("已指派责任人", fivesService.assign(id, body.getOwner(), body.getDueDate()));
    }

    @Data
    public static class AssignBody {
        private String owner;
        private LocalDateTime dueDate;
    }

    @PostMapping("/{id}/fix")
    public R<FivesIssue> fix(@PathVariable Long id, @RequestBody FixBody body) {
        return R.ok("整改已提交，等待复查", fivesService.fix(id, body.getFixDesc(), body.getFixImageUrl()));
    }

    @Data
    public static class FixBody {
        private String fixDesc;
        private String fixImageUrl;
    }

    @PostMapping("/{id}/review")
    @RequireRoles({MesConst.Role.TEAM_LEADER, MesConst.Role.QC})
    public R<FivesIssue> review(@PathVariable Long id) {
        return R.ok("复查完成，等待审核", fivesService.review(id));
    }

    @PostMapping("/{id}/audit")
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<FivesIssue> audit(@PathVariable Long id, @RequestBody AuditBody body) {
        return R.ok("审核完成", fivesService.audit(id, body.getResult(), body.getRemark(), body.getScore()));
    }

    @Data
    public static class AuditBody {
        private String result;
        private String remark;
        private Integer score;
    }

    @GetMapping("/stats")
    public R<Map<String, Object>> stats(@RequestParam(defaultValue = "30") int days) {
        return R.ok(fivesService.stats(days));
    }

    @PostMapping("/overdue-scan")
    public R<Integer> overdueScan() {
        int count = fivesService.overdueScan();
        return R.ok("本次发现 " + count + " 条逾期问题", count);
    }
}
