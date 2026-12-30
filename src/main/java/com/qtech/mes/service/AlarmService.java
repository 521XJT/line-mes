package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.SysAlarm;
import com.qtech.mes.mapper.SysAlarmMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 告警服务：异常统一汇聚到告警中心（页面弹窗展示，后续可对接钉钉）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlarmService {

    private final SysAlarmMapper alarmMapper;

    /**
     * 产生一条告警。同一业务对象 + 同一类型 + 未处理时不重复推送，避免刷屏。
     */
    public SysAlarm raise(String type, String level, String title, String content,
                          String bizType, String bizNo, String receiverRole) {
        Long exists = alarmMapper.selectCount(new LambdaQueryWrapper<SysAlarm>()
                .eq(SysAlarm::getAlarmType, type)
                .eq(bizNo != null, SysAlarm::getBizNo, bizNo)
                .ne(SysAlarm::getStatus, MesConst.Alarm.HANDLED));
        if (exists != null && exists > 0) {
            return null;
        }
        SysAlarm alarm = new SysAlarm();
        alarm.setAlarmType(type);
        alarm.setAlarmLevel(level);
        alarm.setTitle(title);
        alarm.setContent(content);
        alarm.setBizType(bizType);
        alarm.setBizNo(bizNo);
        alarm.setReceiverRole(receiverRole);
        alarm.setStatus(MesConst.Alarm.UNREAD);
        alarm.setCreateTime(LocalDateTime.now());
        alarmMapper.insert(alarm);
        log.info("[告警] {} {} {}", level, title, content);
        return alarm;
    }

    public Page<SysAlarm> page(long pageNum, long pageSize, String status, String type) {
        return alarmMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<SysAlarm>()
                .eq(status != null && !status.isBlank(), SysAlarm::getStatus, status)
                .eq(type != null && !type.isBlank(), SysAlarm::getAlarmType, type)
                .orderByDesc(SysAlarm::getCreateTime));
    }

    public List<SysAlarm> unreadTop(int limit) {
        return alarmMapper.selectList(new LambdaQueryWrapper<SysAlarm>()
                .ne(SysAlarm::getStatus, MesConst.Alarm.HANDLED)
                .orderByDesc(SysAlarm::getCreateTime)
                .last("limit " + limit));
    }

    public long unreadCount() {
        return alarmMapper.selectCount(new LambdaQueryWrapper<SysAlarm>()
                .eq(SysAlarm::getStatus, MesConst.Alarm.UNREAD));
    }

    public void markRead(Long id) {
        SysAlarm alarm = alarmMapper.selectById(id);
        if (alarm != null && MesConst.Alarm.UNREAD.equals(alarm.getStatus())) {
            alarm.setStatus(MesConst.Alarm.READ);
            alarmMapper.updateById(alarm);
        }
    }

    public SysAlarm byId(Long id) {
        return id == null ? null : alarmMapper.selectById(id);
    }

    public void handle(Long id, String remark) {
        SysAlarm alarm = alarmMapper.selectById(id);
        if (alarm == null) {
            return;
        }
        alarm.setStatus(MesConst.Alarm.HANDLED);
        alarm.setHandleBy(UserContext.operator());
        alarm.setHandleTime(LocalDateTime.now());
        alarm.setHandleRemark(remark);
        alarmMapper.updateById(alarm);
    }

    public void markAllRead() {
        SysAlarm update = new SysAlarm();
        update.setStatus(MesConst.Alarm.READ);
        alarmMapper.update(update, new LambdaQueryWrapper<SysAlarm>()
                .eq(SysAlarm::getStatus, MesConst.Alarm.UNREAD));
    }
}
