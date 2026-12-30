package com.qtech.mes.controller;

import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.SysAlarm;
import com.qtech.mes.service.AlarmService;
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

/** 告警中心接口 */
@RestController
@RequestMapping("/api/alarm")
@RequiredArgsConstructor
public class AlarmController {

    private final AlarmService alarmService;

    @GetMapping("/page")
    public R<PageResult<SysAlarm>> page(@RequestParam(defaultValue = "1") long pageNum,
                                        @RequestParam(defaultValue = "10") long pageSize,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(required = false) String type) {
        return R.ok(PageResult.of(alarmService.page(pageNum, pageSize, status, type)));
    }

    @GetMapping("/unread")
    public R<List<SysAlarm>> unread(@RequestParam(defaultValue = "10") int limit) {
        return R.ok(alarmService.unreadTop(limit));
    }

    @GetMapping("/unread-count")
    public R<Long> unreadCount() {
        return R.ok(alarmService.unreadCount());
    }

    @PostMapping("/{id}/read")
    public R<Void> read(@PathVariable Long id) {
        alarmService.markRead(id);
        return R.ok();
    }

    @PostMapping("/read-all")
    public R<Void> readAll() {
        alarmService.markAllRead();
        return R.ok();
    }

    @PostMapping("/{id}/handle")
    public R<Void> handle(@PathVariable Long id, @RequestBody HandleBody body) {
        alarmService.handle(id, body.getRemark());
        return R.ok("已处理", null);
    }

    @Data
    public static class HandleBody {
        private String remark;
    }
}
