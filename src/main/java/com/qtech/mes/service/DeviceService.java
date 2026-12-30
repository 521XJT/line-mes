package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.dto.OeeCalcRequest;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.DeviceMaintain;
import com.qtech.mes.entity.DeviceOee;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.DeviceCheckMapper;
import com.qtech.mes.mapper.DeviceFaultMapper;
import com.qtech.mes.mapper.DeviceMaintainMapper;
import com.qtech.mes.mapper.DeviceOeeMapper;
import com.qtech.mes.mapper.ProdWipLogMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 设备管理服务：点检、保养、故障报修、OEE。
 * 设备无法自动采集时，全部支持人工填报，后续可平滑替换为 PLC 采集。
 */
@Service
@RequiredArgsConstructor
public class DeviceService {

    private final BaseDeviceMapper deviceMapper;
    private final DeviceCheckMapper checkMapper;
    private final DeviceMaintainMapper maintainMapper;
    private final DeviceFaultMapper faultMapper;
    private final DeviceOeeMapper oeeMapper;
    private final ProdWipLogMapper wipLogMapper;
    private final AlarmService alarmService;

    private static final Map<String, String> CHECK_ITEMS = new LinkedHashMap<>();

    static {
        CHECK_ITEMS.put("SMT_MOUNT", "吸嘴无堵塞/破损|真空值正常|导轨无异物|安全门联锁有效|气压≥0.5MPa|抛料盒已清空");
        CHECK_ITEMS.put("SMT_PRINT", "钢网无变形|刮刀无缺口|锡膏回温记录|印刷平台清洁|视觉对位正常");
        CHECK_ITEMS.put("SPI", "光源亮度正常|相机镜头清洁|标定块校验|传送轨道顺畅");
        CHECK_ITEMS.put("AOI", "光源无衰减|相机对焦正常|程序版本正确|传送轨道顺畅");
        CHECK_ITEMS.put("XRAY", "射线管预热完成|铅门联锁有效|图像清晰度正常|辐射警示灯正常");
        CHECK_ITEMS.put("PLASMA", "真空度正常|气体流量正常|腔体清洁|放电观察窗无污染");
        CHECK_ITEMS.put("WIRE_BOND", "劈刀寿命未超限|金线余量充足|焊接温度正常|负压穿线正常|加热块温度≤120℃");
        CHECK_ITEMS.put("DISPENSE", "针头无堵塞|胶量设定正确|点胶重量抽检合格|平台清洁");
        CHECK_ITEMS.put("AA", "UV灯能量正常|吸嘴无磨损|载具定位准确|CPS 曲线正常|光源稳定");
        CHECK_ITEMS.put("UV", "UV灯管计时正常|照射距离正确|排风正常");
        CHECK_ITEMS.put("TEST", "测试治具触点清洁|测试程序版本正确|ESD 接地良好");
    }

    // ------------------------------------------------------------ 点检任务 --

    /** 生成某日点检任务（幂等：已存在则跳过） */
    @Transactional
    public int generateCheckPlan(LocalDate date) {
        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<BaseDevice>()
                .ne(BaseDevice::getStatus, "SCRAPPED"));
        int created = 0;
        for (BaseDevice device : devices) {
            Long exists = checkMapper.selectCount(new LambdaQueryWrapper<DeviceCheck>()
                    .eq(DeviceCheck::getDeviceCode, device.getDeviceCode())
                    .eq(DeviceCheck::getPlanDate, date));
            if (exists != null && exists > 0) {
                continue;
            }
            DeviceCheck check = new DeviceCheck();
            check.setDeviceCode(device.getDeviceCode());
            check.setDeviceName(device.getDeviceName());
            check.setCheckType(device.getCheckCycleDays() != null && device.getCheckCycleDays() >= 7
                    ? "WEEKLY" : "DAILY");
            check.setPlanDate(date);
            check.setCheckItems(CHECK_ITEMS.getOrDefault(device.getDeviceType(),
                    "外观清洁|运行声音正常|安全装置有效|线缆无破损"));
            check.setStatus("TODO");
            checkMapper.insert(check);
            created++;
        }
        return created;
    }

    /** 按设备编号查设备（找不到返回 null）。供 AI 助手解析写操作参数。 */
    public BaseDevice byCode(String deviceCode) {
        if (deviceCode == null || deviceCode.isBlank()) {
            return null;
        }
        return deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, deviceCode.trim().toUpperCase()));
    }

    /** 为指定设备生成某日点检任务（幂等）。供 AI 助手"生成今日点检任务"能力调用。 */
    @Transactional
    public int generateCheckPlanFor(String deviceCode, LocalDate date) {
        if (deviceCode == null || deviceCode.isBlank()) {
            throw new BizException(400, "请提供设备编号");
        }
        BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, deviceCode.trim().toUpperCase()));
        if (device == null) {
            throw new BizException(404, "设备不存在：" + deviceCode);
        }
        Long exists = checkMapper.selectCount(new LambdaQueryWrapper<DeviceCheck>()
                .eq(DeviceCheck::getDeviceCode, device.getDeviceCode())
                .eq(DeviceCheck::getPlanDate, date));
        if (exists != null && exists > 0) {
            return 0;
        }
        DeviceCheck check = new DeviceCheck();
        check.setDeviceCode(device.getDeviceCode());
        check.setDeviceName(device.getDeviceName());
        check.setCheckType(device.getCheckCycleDays() != null && device.getCheckCycleDays() >= 7
                ? "WEEKLY" : "DAILY");
        check.setPlanDate(date);
        check.setCheckItems(CHECK_ITEMS.getOrDefault(device.getDeviceType(),
                "外观清洁|运行声音正常|安全装置有效|线缆无破损"));
        check.setStatus("TODO");
        checkMapper.insert(check);
        return 1;
    }

    @Transactional
    public DeviceCheck submitCheck(DeviceCheck check) {
        if (check.getId() == null) {
            throw new BizException(400, "点检任务不存在");
        }
        DeviceCheck db = checkMapper.selectById(check.getId());
        if (db == null) {
            throw new BizException(404, "点检任务不存在");
        }
        db.setCheckDate(LocalDateTime.now());
        db.setChecker(UserContext.operator());
        db.setResult(check.getResult() == null ? MesConst.Result.OK : check.getResult());
        db.setAbnormalDesc(check.getAbnormalDesc());
        db.setCheckItems(check.getCheckItems() == null ? db.getCheckItems() : check.getCheckItems());
        db.setRemark(check.getRemark());
        db.setStatus("DONE");
        checkMapper.updateById(db);

        if (MesConst.Result.NG.equalsIgnoreCase(db.getResult())) {
            alarmService.raise(MesConst.Alarm.TYPE_DEVICE_FAULT, MesConst.Alarm.LEVEL_HIGH,
                    "点检发现异常：" + db.getDeviceName(),
                    db.getAbnormalDesc() == null ? "点检结果异常，请设备工程师处理" : db.getAbnormalDesc(),
                    "DEVICE", db.getDeviceCode(), MesConst.Role.EQUIPMENT_ENGINEER);
        }
        return db;
    }

    public Page<DeviceCheck> checkPage(long pageNum, long pageSize, String status, LocalDate date) {
        return checkMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<DeviceCheck>()
                .eq(status != null && !status.isBlank(), DeviceCheck::getStatus, status)
                .eq(date != null, DeviceCheck::getPlanDate, date)
                .orderByDesc(DeviceCheck::getPlanDate)
                .orderByAsc(DeviceCheck::getDeviceCode));
    }

    // -------------------------------------------------------------- 保养计划 --

    /** 按保养周期自动生成保养任务 */
    @Transactional
    public int generateMaintainPlan(LocalDate date) {
        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<>());
        int created = 0;
        for (BaseDevice device : devices) {
            Long exists = maintainMapper.selectCount(new LambdaQueryWrapper<DeviceMaintain>()
                    .eq(DeviceMaintain::getDeviceCode, device.getDeviceCode())
                    .eq(DeviceMaintain::getPlanDate, date));
            if (exists != null && exists > 0) {
                continue;
            }
            DeviceMaintain last = maintainMapper.selectOne(new LambdaQueryWrapper<DeviceMaintain>()
                    .eq(DeviceMaintain::getDeviceCode, device.getDeviceCode())
                    .eq(DeviceMaintain::getStatus, "DONE")
                    .orderByDesc(DeviceMaintain::getActualDate)
                    .last("limit 1"));
            int cycle = device.getMaintainCycleDays() == null ? 30 : device.getMaintainCycleDays();
            LocalDate due = last == null || last.getActualDate() == null
                    ? date
                    : last.getActualDate().toLocalDate().plusDays(cycle);
            if (due.isAfter(date)) {
                continue;
            }
            DeviceMaintain maintain = new DeviceMaintain();
            maintain.setDeviceCode(device.getDeviceCode());
            maintain.setDeviceName(device.getDeviceName());
            maintain.setMaintainType(cycle <= 31 ? "MONTHLY" : (cycle <= 95 ? "QUARTERLY" : "HALF_YEAR"));
            maintain.setPlanDate(date);
            maintain.setItems(maintainItems(device.getDeviceType()));
            maintain.setStatus("TODO");
            maintainMapper.insert(maintain);
            created++;
        }
        return created;
    }

    private String maintainItems(String deviceType) {
        return switch (deviceType == null ? "" : deviceType) {
            case "SMT_MOUNT" -> "清洁过滤器|X/Y 轴加润滑油|真空系统检查|驱动马达检查|清洁相机镜头|校正贴装精度";
            case "WIRE_BOND" -> "更换劈刀（寿命 350 万次）|清洁线夹|检查加热块温度|检查负压系统";
            case "PLASMA" -> "清洁腔体|更换密封圈|检查气体管路|校验真空度";
            case "AA" -> "清洁光学镜头|校准光源|检查 UV 灯能量|载具精度校验";
            case "DISPENSE" -> "清洗针头与胶路|检查胶量精度|清洁平台";
            default -> "清洁保养|紧固检查|精度校验|安全检查";
        };
    }

    @Transactional
    public DeviceMaintain submitMaintain(DeviceMaintain req) {
        DeviceMaintain db = maintainMapper.selectById(req.getId());
        if (db == null) {
            throw new BizException(404, "保养任务不存在");
        }
        db.setActualDate(LocalDateTime.now());
        db.setMaintainer(UserContext.operator());
        db.setStatus("DONE");
        db.setItems(req.getItems() == null ? db.getItems() : req.getItems());
        db.setCost(req.getCost());
        db.setRemark(req.getRemark());
        maintainMapper.updateById(db);
        return db;
    }

    public Page<DeviceMaintain> maintainPage(long pageNum, long pageSize, String status) {
        return maintainMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<DeviceMaintain>()
                .eq(status != null && !status.isBlank(), DeviceMaintain::getStatus, status)
                .orderByAsc(DeviceMaintain::getPlanDate));
    }

    // ------------------------------------------------------------ 故障报修 --

    @Transactional
    public DeviceFault reportFault(DeviceFault fault) {
        if (fault.getDeviceCode() == null || fault.getDeviceCode().isBlank()) {
            throw new BizException(400, "请选择故障设备");
        }
        BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, fault.getDeviceCode()));
        if (device == null) {
            throw new BizException(404, "设备不存在");
        }
        fault.setId(null);
        fault.setFaultNo("FT" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")));
        fault.setDeviceName(device.getDeviceName());
        fault.setFaultTime(fault.getFaultTime() == null ? LocalDateTime.now() : fault.getFaultTime());
        fault.setReporter(UserContext.operator());
        fault.setStatus("OPEN");
        if (fault.getFaultLevel() == null) {
            fault.setFaultLevel("MIDDLE");
        }
        faultMapper.insert(fault);

        device.setStatus("FAULT");
        deviceMapper.updateById(device);

        alarmService.raise(MesConst.Alarm.TYPE_DEVICE_FAULT,
                "HIGH".equals(fault.getFaultLevel()) ? MesConst.Alarm.LEVEL_HIGH : MesConst.Alarm.LEVEL_MIDDLE,
                "设备故障：" + device.getDeviceName(), fault.getFaultDesc(),
                "DEVICE", device.getDeviceCode(), MesConst.Role.EQUIPMENT_ENGINEER);
        return fault;
    }

    @Transactional
    public DeviceFault closeFault(Long id, String engineer, String handleDesc) {
        DeviceFault fault = faultMapper.selectById(id);
        if (fault == null) {
            throw new BizException(404, "故障单不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        fault.setEngineer(engineer == null ? UserContext.operator() : engineer);
        fault.setHandleDesc(handleDesc);
        fault.setRecoverTime(now);
        fault.setStatus("CLOSED");
        if (fault.getFaultTime() != null) {
            fault.setDownMinutes((int) Duration.between(fault.getFaultTime(), now).toMinutes());
        }
        faultMapper.updateById(fault);

        BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, fault.getDeviceCode()));
        if (device != null) {
            device.setStatus("RUNNING");
            deviceMapper.updateById(device);
        }
        return fault;
    }

    public Page<DeviceFault> faultPage(long pageNum, long pageSize, String status) {
        return faultMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<DeviceFault>()
                .eq(status != null && !status.isBlank(), DeviceFault::getStatus, status)
                .orderByDesc(DeviceFault::getFaultTime));
    }

    /** 故障统计（按月/按设备） */
    public List<Map<String, Object>> faultRank(int days) {
        LocalDateTime from = LocalDateTime.now().minusDays(days);
        List<DeviceFault> faults = faultMapper.selectList(new LambdaQueryWrapper<DeviceFault>()
                .ge(DeviceFault::getFaultTime, from));
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (DeviceFault f : faults) {
            Map<String, Object> item = grouped.computeIfAbsent(f.getDeviceCode(), k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("deviceCode", f.getDeviceCode());
                m.put("deviceName", f.getDeviceName());
                m.put("count", 0);
                m.put("downMinutes", 0);
                return m;
            });
            item.put("count", ((Number) item.get("count")).intValue() + 1);
            item.put("downMinutes", ((Number) item.get("downMinutes")).intValue()
                    + (f.getDownMinutes() == null ? 0 : f.getDownMinutes()));
        }
        List<Map<String, Object>> list = new ArrayList<>(grouped.values());
        list.sort((a, b) -> ((Number) b.get("downMinutes")).intValue()
                - ((Number) a.get("downMinutes")).intValue());
        return list;
    }

    // ---------------------------------------------------------------- OEE --

    /** 计算并保存 OEE：稼动率 × 性能 × 良率 */
    @Transactional
    public DeviceOee calcOee(OeeCalcRequest req) {
        if (req.getDeviceCode() == null || req.getStatDate() == null) {
            throw new BizException(400, "设备与统计日期不能为空");
        }
        BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, req.getDeviceCode()));
        if (device == null) {
            throw new BizException(404, "设备不存在");
        }
        int plan = req.getPlanMinutes() == null || req.getPlanMinutes() <= 0 ? 1440 : req.getPlanMinutes();
        int down = req.getDownMinutes() == null ? 0 : req.getDownMinutes();
        int run = Math.max(plan - down, 0);
        int total = req.getTotalQty() == null ? 0 : req.getTotalQty();
        int good = req.getGoodQty() == null ? 0 : req.getGoodQty();
        BigDecimal ideal = req.getIdealCycleTime() == null ? new BigDecimal("3") : req.getIdealCycleTime();

        BigDecimal availability = ratio(run, plan);
        BigDecimal runSeconds = BigDecimal.valueOf(run).multiply(BigDecimal.valueOf(60));
        BigDecimal performance = runSeconds.compareTo(BigDecimal.ZERO) <= 0 ? BigDecimal.ZERO
                : ideal.multiply(BigDecimal.valueOf(total))
                        .divide(runSeconds, 6, RoundingMode.HALF_UP)
                        .min(BigDecimal.ONE);
        BigDecimal quality = total <= 0 ? BigDecimal.ZERO : ratio(good, total);
        BigDecimal oee = availability.multiply(performance).multiply(quality)
                .setScale(4, RoundingMode.HALF_UP);

        String shift = req.getShift() == null ? "DAY" : req.getShift();
        DeviceOee row = oeeMapper.selectOne(new LambdaQueryWrapper<DeviceOee>()
                .eq(DeviceOee::getDeviceCode, req.getDeviceCode())
                .eq(DeviceOee::getStatDate, req.getStatDate())
                .eq(DeviceOee::getShift, shift));
        if (row == null) {
            row = new DeviceOee();
            row.setDeviceCode(req.getDeviceCode());
            row.setStatDate(req.getStatDate());
            row.setShift(shift);
        }
        row.setDeviceName(device.getDeviceName());
        row.setPlanMinutes(plan);
        row.setRunMinutes(run);
        row.setDownMinutes(down);
        row.setIdealCycleTime(ideal);
        row.setTotalQty(total);
        row.setGoodQty(good);
        row.setAvailability(availability);
        row.setPerformance(performance.setScale(4, RoundingMode.HALF_UP));
        row.setQuality(quality.setScale(4, RoundingMode.HALF_UP));
        row.setOee(oee);
        if (row.getId() == null) {
            oeeMapper.insert(row);
        } else {
            oeeMapper.updateById(row);
        }
        return row;
    }

    /**
     * 自动计算某日 OEE：产量取自当日过站记录，停机时间取自故障记录。
     * 设备能联网时这里可以换成 PLC 直接采集。
     */
    @Transactional
    public List<DeviceOee> autoCalcDaily(LocalDate date) {
        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getStatus, "RUNNING"));
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();
        List<DeviceOee> result = new ArrayList<>();
        for (BaseDevice device : devices) {
            List<ProdWipLog> logs = wipLogMapper.selectList(new LambdaQueryWrapper<ProdWipLog>()
                    .eq(ProdWipLog::getDeviceCode, device.getDeviceCode())
                    .ge(ProdWipLog::getOutTime, dayStart)
                    .lt(ProdWipLog::getOutTime, dayEnd));
            List<DeviceFault> faults = faultMapper.selectList(new LambdaQueryWrapper<DeviceFault>()
                    .eq(DeviceFault::getDeviceCode, device.getDeviceCode())
                    .ge(DeviceFault::getFaultTime, dayStart)
                    .lt(DeviceFault::getFaultTime, dayEnd));
            int down = 0;
            for (DeviceFault f : faults) {
                down += f.getDownMinutes() == null ? 60 : f.getDownMinutes();
            }
            OeeCalcRequest req = new OeeCalcRequest();
            req.setDeviceCode(device.getDeviceCode());
            req.setStatDate(date);
            req.setShift("DAY");
            req.setPlanMinutes(1440);
            req.setDownMinutes(down);
            req.setIdealCycleTime(new BigDecimal("3"));
            req.setTotalQty(logs.size());
            req.setGoodQty((int) logs.stream()
                    .filter(l -> MesConst.Result.PASS.equals(l.getResult())).count());
            if (req.getTotalQty() == 0) {
                continue;
            }
            result.add(calcOee(req));
        }
        return result;
    }

    private BigDecimal ratio(int part, int total) {
        if (total <= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(part).divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }

    public List<DeviceOee> oeeList(LocalDate date, String deviceCode) {
        return oeeMapper.selectList(new LambdaQueryWrapper<DeviceOee>()
                .eq(date != null, DeviceOee::getStatDate, date)
                .eq(deviceCode != null && !deviceCode.isBlank(), DeviceOee::getDeviceCode, deviceCode)
                .orderByDesc(DeviceOee::getStatDate)
                .orderByAsc(DeviceOee::getDeviceCode));
    }

    /** OEE 趋势：按天汇总平均 OEE */
    public List<Map<String, Object>> oeeTrend(int days) {
        int window = Math.max(days, 1);
        LocalDate to = latestOeeDate();
        LocalDate from = to.minusDays(window - 1L);
        List<DeviceOee> rows = oeeMapper.selectList(new LambdaQueryWrapper<DeviceOee>()
                .ge(DeviceOee::getStatDate, from)
                .le(DeviceOee::getStatDate, to)
                .orderByAsc(DeviceOee::getStatDate));
        Map<LocalDate, List<DeviceOee>> grouped = new LinkedHashMap<>();
        rows.forEach(r -> grouped.computeIfAbsent(r.getStatDate(), k -> new ArrayList<>()).add(r));
        List<Map<String, Object>> list = new ArrayList<>();
        grouped.forEach((date, items) -> {
            BigDecimal sum = BigDecimal.ZERO;
            BigDecimal aSum = BigDecimal.ZERO;
            BigDecimal pSum = BigDecimal.ZERO;
            BigDecimal qSum = BigDecimal.ZERO;
            for (DeviceOee o : items) {
                sum = sum.add(o.getOee() == null ? BigDecimal.ZERO : o.getOee());
                aSum = aSum.add(o.getAvailability() == null ? BigDecimal.ZERO : o.getAvailability());
                pSum = pSum.add(o.getPerformance() == null ? BigDecimal.ZERO : o.getPerformance());
                qSum = qSum.add(o.getQuality() == null ? BigDecimal.ZERO : o.getQuality());
            }
            int n = items.size();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", date.toString());
            item.put("oee", sum.divide(BigDecimal.valueOf(n), 4, RoundingMode.HALF_UP));
            item.put("availability", aSum.divide(BigDecimal.valueOf(n), 4, RoundingMode.HALF_UP));
            item.put("performance", pSum.divide(BigDecimal.valueOf(n), 4, RoundingMode.HALF_UP));
            item.put("quality", qSum.divide(BigDecimal.valueOf(n), 4, RoundingMode.HALF_UP));
            item.put("deviceCount", n);
            list.add(item);
        });
        return list;
    }

    /** 最近一个已出 OEE 统计的日期；生产环境有当日数据时就是当天。 */
    private LocalDate latestOeeDate() {
        DeviceOee last = oeeMapper.selectOne(new LambdaQueryWrapper<DeviceOee>()
                .orderByDesc(DeviceOee::getStatDate)
                .last("limit 1"));
        return last == null || last.getStatDate() == null ? LocalDate.now() : last.getStatDate();
    }

    public Map<String, Object> deviceStatusSummary() {
        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<>());
        Map<String, Object> map = new HashMap<>();
        int running = 0;
        int fault = 0;
        for (BaseDevice d : devices) {
            if ("RUNNING".equals(d.getStatus())) {
                running++;
            } else if ("FAULT".equals(d.getStatus())) {
                fault++;
            }
        }
        map.put("total", devices.size());
        map.put("running", running);
        map.put("fault", fault);
        map.put("stop", devices.size() - running - fault);
        return map;
    }
}
