package com.qtech.mes.controller;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.dto.MaterialFeedRequest;
import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.BaseMaterialBatch;
import com.qtech.mes.entity.ProdMaterialRecord;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.MaterialService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 物料防错与库存操作接口 */
@RestController
@RequestMapping("/api/material-ops")
@RequiredArgsConstructor
public class MaterialOpsController {

    private final MaterialService materialService;

    /** 扫码上料（防错核心） */
    @PostMapping("/feed")
    @RequireRoles({MesConst.Role.OPERATOR, MesConst.Role.TEAM_LEADER})
    public R<Map<String, Object>> feed(@RequestBody MaterialFeedRequest req) {
        Map<String, Object> data = materialService.feed(req);
        return MesConst.Result.BLOCK.equals(data.get("result"))
                ? R.fail(409, (String) data.get("message"))
                : R.ok((String) data.get("message"), data);
    }

    @PostMapping("/stock-in")
    @RequireRoles({MesConst.Role.TEAM_LEADER})
    public R<BaseMaterialBatch> stockIn(@RequestBody StockInBody body) {
        return R.ok("入库成功", materialService.stockIn(body.getMaterialCode(), body.getBatchNo(),
                body.getQty() == null ? BigDecimal.ZERO : body.getQty(), body.getSupplier()));
    }

    @Data
    public static class StockInBody {
        private String materialCode;
        private String batchNo;
        private BigDecimal qty;
        private String supplier;
    }

    @GetMapping("/record/page")
    public R<PageResult<ProdMaterialRecord>> records(@RequestParam(defaultValue = "1") long pageNum,
                                                     @RequestParam(defaultValue = "10") long pageSize,
                                                     @RequestParam(required = false) String woNo,
                                                     @RequestParam(required = false) String result) {
        return R.ok(PageResult.of(materialService.records(pageNum, pageSize, woNo, result)));
    }

    @GetMapping("/consumption/{woNo}")
    public R<List<Map<String, Object>>> consumption(@PathVariable String woNo) {
        return R.ok(materialService.consumptionOf(woNo));
    }

    @GetMapping("/shortage")
    public R<List<BaseMaterial>> shortage() {
        return R.ok(materialService.shortageList());
    }
}
