package com.qtech.mes.controller;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.dto.OeeCalcRequest;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.DeviceMaintain;
import com.qtech.mes.entity.DeviceOee;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.DeviceService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 设备管理接口：点检、保养、故障、OEE */
@RestController
@RequestMapping("/api/device-ops")
@RequiredArgsConstructor
public class DeviceOpsController {

    private final DeviceService deviceService;

    // -------------------------------------------------------------- 点检 --

    @PostMapping("/check/generate")
    @RequireRoles({MesConst.Role.EQUIPMENT_ENGINEER, MesConst.Role.TEAM_LEADER})
    public R<Integer> generateCheck(@RequestParam(required = false)
                                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        int created = deviceService.generateCheckPlan(date == null ? LocalDate.now() : date);
        return R.ok("已生成 " + created + " 条点检任务", created);
    }

    @GetMapping("/check/page")
    public R<PageResult<DeviceCheck>> checkPage(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "10") long pageSize,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false)
                                                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return R.ok(PageResult.of(deviceService.checkPage(pageNum, pageSize, status, date)));
    }

    @PostMapping("/check/submit")
    public R<DeviceCheck> submitCheck(@RequestBody DeviceCheck check) {
        return R.ok("点检已提交", deviceService.submitCheck(check));
    }

    // -------------------------------------------------------------- 保养 --

    @PostMapping("/maintain/generate")
    @RequireRoles({MesConst.Role.EQUIPMENT_ENGINEER})
    public R<Integer> generateMaintain(@RequestParam(required = false)
                                       @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        int created = deviceService.generateMaintainPlan(date == null ? LocalDate.now() : date);
        return R.ok("已生成 " + created + " 条保养任务", created);
    }

    @GetMapping("/maintain/page")
    public R<PageResult<DeviceMaintain>> maintainPage(@RequestParam(defaultValue = "1") long pageNum,
                                                      @RequestParam(defaultValue = "10") long pageSize,
                                                      @RequestParam(required = false) String status) {
        return R.ok(PageResult.of(deviceService.maintainPage(pageNum, pageSize, status)));
    }

    @PostMapping("/maintain/submit")
    public R<DeviceMaintain> submitMaintain(@RequestBody DeviceMaintain maintain) {
        return R.ok("保养已登记", deviceService.submitMaintain(maintain));
    }

    // -------------------------------------------------------------- 故障 --

    @PostMapping("/fault")
    public R<DeviceFault> reportFault(@RequestBody DeviceFault fault) {
        return R.ok("故障已上报，已通知设备工程师", deviceService.reportFault(fault));
    }

    @GetMapping("/fault/page")
    public R<PageResult<DeviceFault>> faultPage(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "10") long pageSize,
                                                @RequestParam(required = false) String status) {
        return R.ok(PageResult.of(deviceService.faultPage(pageNum, pageSize, status)));
    }

    @PostMapping("/fault/{id}/close")
    @RequireRoles({MesConst.Role.EQUIPMENT_ENGINEER})
    public R<DeviceFault> closeFault(@PathVariable Long id, @RequestBody CloseBody body) {
        return R.ok("故障已闭环", deviceService.closeFault(id, body.getEngineer(), body.getHandleDesc()));
    }

    @Data
    public static class CloseBody {
        private String engineer;
        private String handleDesc;
    }

    @GetMapping("/fault-rank")
    public R<List<Map<String, Object>>> faultRank(@RequestParam(defaultValue = "30") int days) {
        return R.ok(deviceService.faultRank(days));
    }

    // --------------------------------------------------------------- OEE --

    @PostMapping("/oee/calc")
    public R<DeviceOee> calcOee(@RequestBody OeeCalcRequest req) {
        return R.ok("OEE 已计算", deviceService.calcOee(req));
    }

    @PostMapping("/oee/auto")
    @RequireRoles({MesConst.Role.EQUIPMENT_ENGINEER, MesConst.Role.TEAM_LEADER})
    public R<List<DeviceOee>> autoOee(@RequestParam(required = false)
                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        List<DeviceOee> list = deviceService.autoCalcDaily(date == null ? LocalDate.now() : date);
        return R.ok("已自动计算 " + list.size() + " 台设备的 OEE", list);
    }

    @GetMapping("/oee/list")
    public R<List<DeviceOee>> oeeList(@RequestParam(required = false)
                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                      @RequestParam(required = false) String deviceCode) {
        return R.ok(deviceService.oeeList(date, deviceCode));
    }

    @GetMapping("/oee/trend")
    public R<List<Map<String, Object>>> oeeTrend(@RequestParam(defaultValue = "7") int days) {
        return R.ok(deviceService.oeeTrend(days));
    }

    @GetMapping("/status-summary")
    public R<Map<String, Object>> statusSummary() {
        return R.ok(deviceService.deviceStatusSummary());
    }
}
