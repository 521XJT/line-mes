package com.qtech.mes.job;

import com.qtech.mes.service.AlarmService;
import com.qtech.mes.service.DeviceService;
import com.qtech.mes.service.FivesService;
import com.qtech.mes.service.ReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 定时任务：
 * 1) 每天 07:00 生成设备点检任务与保养任务，并扫描 5S 逾期；
 * 2) 每天 23:40 自动计算 OEE 并扫描不良率异常。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledJob {

    private final DeviceService deviceService;
    private final FivesService fivesService;
    private final ReportService reportService;

    @Scheduled(cron = "0 0 7 * * ?")
    public void morningTasks() {
        int checks = deviceService.generateCheckPlan(LocalDate.now());
        int maintains = deviceService.generateMaintainPlan(LocalDate.now());
        int overdue = fivesService.overdueScan();
        log.info("[定时任务] 生成点检任务 {} 条，保养任务 {} 条，5S 逾期 {} 条", checks, maintains, overdue);
    }

    @Scheduled(cron = "0 40 23 * * ?")
    public void nightTasks() {
        int oee = deviceService.autoCalcDaily(LocalDate.now()).size();
        log.info("[定时任务] 自动计算 {} 台设备 OEE", oee);
    }
}
