package com.qtech.mes.controller;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.dto.WipFlowRequest;
import com.qtech.mes.entity.ProdReport;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.WipService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 在制品过站与报工接口 */
@RestController
@RequestMapping("/api/wip")
@RequiredArgsConstructor
public class WipController {

    private final WipService wipService;

    @GetMapping("/page")
    public R<PageResult<ProdWip>> page(@RequestParam(defaultValue = "1") long pageNum,
                                       @RequestParam(defaultValue = "10") long pageSize,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) String keyword) {
        return R.ok(PageResult.of(wipService.page(pageNum, pageSize, status, keyword)));
    }

    @GetMapping("/{sn}")
    public R<ProdWip> bySn(@PathVariable String sn) {
        return R.ok(wipService.bySn(sn));
    }

    @GetMapping("/logs/{sn}")
    public R<List<ProdWipLog>> logs(@PathVariable String sn) {
        return R.ok(wipService.logsOf(sn));
    }

    /** 扫码过站（核心接口，含防跳工序/防重复/时效校验） */
    @PostMapping("/flow")
    @RequireRoles({MesConst.Role.OPERATOR, MesConst.Role.TEAM_LEADER, MesConst.Role.QC})
    public R<Map<String, Object>> flow(@RequestBody WipFlowRequest req) {
        Map<String, Object> data = wipService.flow(req);
        return R.ok((String) data.get("message"), data);
    }

    /** 手工报工（设备无法联网时的补充录入） */
    @PostMapping("/report")
    @RequireRoles({MesConst.Role.OPERATOR, MesConst.Role.TEAM_LEADER})
    public R<ProdReport> report(@RequestBody ProdReport report) {
        return R.ok("报工成功", wipService.manualReport(report));
    }

    /** 挂起 / 解挂 */
    @PostMapping("/hold")
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<Void> hold(@RequestBody HoldBody body) {
        wipService.hold(body.getSn(), body.isHold(), body.getReason());
        return R.ok(body.isHold() ? "已挂起" : "已解挂", null);
    }

    @Data
    public static class HoldBody {
        private String sn;
        private boolean hold;
        private String reason;
    }
}
