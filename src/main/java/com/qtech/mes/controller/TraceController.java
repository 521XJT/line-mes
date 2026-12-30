package com.qtech.mes.controller;

import com.qtech.mes.common.R;
import com.qtech.mes.service.TraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 全链路追溯接口 */
@RestController
@RequestMapping("/api/trace")
@RequiredArgsConstructor
public class TraceController {

    private final TraceService traceService;

    /** 正向追溯：输入产品二维码，返回完整履历 */
    @GetMapping("/{sn}")
    public R<Map<String, Object>> trace(@PathVariable String sn) {
        return R.ok(traceService.trace(sn));
    }

    /** 反向追溯：输入物料批次，返回受影响的工单 */
    @GetMapping("/batch/{batchNo}")
    public R<Map<String, Object>> traceByBatch(@PathVariable String batchNo) {
        return R.ok(traceService.traceByBatch(batchNo));
    }

    /** 工单级追溯概况 */
    @GetMapping("/wo/{woNo}")
    public R<Map<String, Object>> traceByWo(@PathVariable String woNo) {
        return R.ok(traceService.traceByWo(woNo));
    }
}
