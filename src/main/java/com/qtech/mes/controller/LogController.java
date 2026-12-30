package com.qtech.mes.controller;

import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.SysOperLog;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.OperLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 操作日志查询（管理员/班组长） */
@RestController
@RequestMapping("/api/log")
@RequiredArgsConstructor
@RequireRoles({"ADMIN", "TEAM_LEADER"})
public class LogController {

    private final OperLogService operLogService;

    @GetMapping("/page")
    public R<PageResult<SysOperLog>> page(@RequestParam(defaultValue = "1") long pageNum,
                                          @RequestParam(defaultValue = "20") long pageSize,
                                          @RequestParam(required = false) String keyword) {
        return R.ok(PageResult.of(operLogService.page(pageNum, pageSize, keyword)));
    }
}
