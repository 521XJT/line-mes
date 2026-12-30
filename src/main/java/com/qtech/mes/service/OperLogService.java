package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.entity.SysOperLog;
import com.qtech.mes.mapper.SysOperLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/** 操作日志服务 */
@Service
@RequiredArgsConstructor
public class OperLogService {

    private final SysOperLogMapper operLogMapper;

    public void save(String module, String action, String bizNo, String operator,
                     String ip, String params, Integer resultCode, Long costMs) {
        SysOperLog log = new SysOperLog();
        log.setModule(module);
        log.setAction(action);
        log.setBizNo(bizNo);
        log.setOperator(operator);
        log.setIp(ip);
        log.setParams(params == null || params.length() > 1900 ? null : params);
        log.setResultCode(resultCode);
        log.setCostMs(costMs);
        log.setCreateTime(LocalDateTime.now());
        operLogMapper.insert(log);
    }

    public Page<SysOperLog> page(long pageNum, long pageSize, String keyword) {
        return operLogMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<SysOperLog>()
                .like(keyword != null && !keyword.isBlank(), SysOperLog::getModule, keyword)
                .orderByDesc(SysOperLog::getCreateTime));
    }
}
