package com.qtech.mes.controller;

import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.dto.LineChangeRequest;
import com.qtech.mes.entity.ProdLineChange;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.WipService;
import com.qtech.mes.service.WorkOrderService;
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

/** 工单与生产执行接口 */
@RestController
@RequestMapping("/api/work-order")
@RequiredArgsConstructor
public class WorkOrderController {

    private final WorkOrderService workOrderService;
    private final WipService wipService;

    @GetMapping("/page")
    public R<PageResult<ProdWorkOrder>> page(@RequestParam(defaultValue = "1") long pageNum,
                                             @RequestParam(defaultValue = "10") long pageSize,
                                             @RequestParam(required = false) String status,
                                             @RequestParam(required = false) String keyword) {
        return R.ok(PageResult.of(workOrderService.page(pageNum, pageSize, status, keyword)));
    }

    @GetMapping("/{woNo}")
    public R<ProdWorkOrder> get(@PathVariable String woNo) {
        return R.ok(workOrderService.getByNo(woNo));
    }

    @GetMapping("/board")
    public R<List<Map<String, Object>>> board() {
        return R.ok(workOrderService.board());
    }

    @GetMapping("/active")
    public R<List<ProdWorkOrder>> active() {
        return R.ok(workOrderService.activeOrders());
    }

    @GetMapping("/count")
    public R<Map<String, Object>> count() {
        return R.ok(workOrderService.countByStatus());
    }

    @PostMapping
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<ProdWorkOrder> create(@RequestBody ProdWorkOrder wo) {
        return R.ok("工单创建成功", workOrderService.create(wo));
    }

    /** 物料齐套校验 */
    @PostMapping("/{woNo}/kit-check")
    public R<Map<String, Object>> kitCheck(@PathVariable String woNo) {
        return R.ok(workOrderService.kitCheck(woNo));
    }

    /** 换线防错校验 */
    @PostMapping("/line-change-check")
    @RequireRoles({MesConst.Role.TEAM_LEADER, MesConst.Role.OPERATOR})
    public R<Map<String, Object>> lineChangeCheck(@RequestBody LineChangeRequest req) {
        return R.ok(workOrderService.lineChangeCheck(req));
    }

    @GetMapping("/line-change-history")
    public R<List<ProdLineChange>> lineChangeHistory(@RequestParam(required = false) String woNo) {
        return R.ok(workOrderService.lineChangeHistory(woNo));
    }

    /** 开工（必须先通过换线校验） */
    @PostMapping("/{woNo}/start")
    @RequireRoles({MesConst.Role.TEAM_LEADER, MesConst.Role.OPERATOR})
    public R<ProdWorkOrder> start(@PathVariable String woNo) {
        return R.ok("工单已开工", workOrderService.start(woNo));
    }

    /** 开工建码：批量生成产品二维码 */
    @PostMapping("/{woNo}/create-wip")
    @RequireRoles({MesConst.Role.TEAM_LEADER, MesConst.Role.OPERATOR})
    public R<List<ProdWip>> createWip(@PathVariable String woNo, @RequestBody QtyBody body) {
        return R.ok("已生成 " + body.getQty() + " 个产品二维码",
                wipService.createBatch(woNo, body.getQty()));
    }

    @Data
    public static class QtyBody {
        private int qty = 1;
    }

    @PostMapping("/{woNo}/status")
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<ProdWorkOrder> changeStatus(@PathVariable String woNo, @RequestBody StatusBody body) {
        List<String> allowed = List.of(MesConst.Wo.PAUSED, MesConst.Wo.RUNNING, MesConst.Wo.CLOSED);
        if (!allowed.contains(body.getStatus())) {
            throw new BizException(400, "不支持的状态: " + body.getStatus());
        }
        return R.ok("状态已更新", workOrderService.changeStatus(woNo, body.getStatus()));
    }

    @Data
    public static class StatusBody {
        private String status;
    }
}
