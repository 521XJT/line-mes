package com.qtech.mes.controller;

import com.qtech.mes.common.R;
import com.qtech.mes.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** 统计报表与看板接口 */
@RestController
@RequestMapping("/api/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @GetMapping("/dashboard")
    public R<Map<String, Object>> dashboard() {
        return R.ok(reportService.dashboard());
    }

    @GetMapping("/production-trend")
    public R<List<Map<String, Object>>> productionTrend(@RequestParam(defaultValue = "7") int days) {
        return R.ok(reportService.productionTrend(days));
    }

    @GetMapping("/yield-by-process")
    public R<List<Map<String, Object>>> yieldByProcess(@RequestParam(required = false) String woNo,
                                                       @RequestParam(defaultValue = "7") int days) {
        return R.ok(reportService.yieldByProcess(woNo, days));
    }

    @GetMapping("/work-order-achievement")
    public R<List<Map<String, Object>>> achievement(@RequestParam(defaultValue = "30") int days) {
        return R.ok(reportService.workOrderAchievement(days));
    }

    @GetMapping("/open-fault-count")
    public R<Long> openFaultCount() {
        return R.ok(reportService.openFaultCount());
    }

    /** 导出 CSV（Excel 可直接打开） */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam String type,
                                         @RequestParam(defaultValue = "30") int days) {
        String csv = reportService.exportCsv(type, days);
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + type + "-report.csv\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(bytes);
    }
}
