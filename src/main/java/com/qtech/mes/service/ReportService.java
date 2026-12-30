package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.ProdReport;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.DeviceFaultMapper;
import com.qtech.mes.mapper.ProdReportMapper;
import com.qtech.mes.mapper.ProdWipMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统计报表与看板服务。
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ProdReportMapper reportMapper;
    private final ProdWorkOrderMapper workOrderMapper;
    private final ProdWipMapper wipMapper;
    private final BaseDeviceMapper deviceMapper;
    private final DeviceFaultMapper faultMapper;
    private final QcService qcService;
    private final FivesService fivesService;
    private final AlarmService alarmService;
    private final DeviceService deviceService;

    /** 首页驾驶舱 KPI */
    public Map<String, Object> dashboard() {
        LocalDate today = LocalDate.now();
        List<ProdReport> todayReports = reportMapper.selectList(new LambdaQueryWrapper<ProdReport>()
                .ge(ProdReport::getReportTime, today.atStartOfDay())
                .lt(ProdReport::getReportTime, today.plusDays(1).atStartOfDay()));
        // 演示库可能停留在最后一个生产日。若今天尚无报工，则按最近生产日展示，
        // 避免产量、趋势与柏拉图因当前日期窗口为空而显示 0 或暂无数据。
        LocalDate latestReportDate = latestReportDate(null);
        LocalDate dataDate = today;
        if (todayReports.isEmpty() && latestReportDate != null && latestReportDate.isBefore(today)) {
            dataDate = latestReportDate;
            todayReports = reportMapper.selectList(new LambdaQueryWrapper<ProdReport>()
                    .ge(ProdReport::getReportTime, dataDate.atStartOfDay())
                    .lt(ProdReport::getReportTime, dataDate.plusDays(1).atStartOfDay()));
        }
        // 产量只统计整机完工报工（AUTO/MANUAL）；工序级报工仅用于良率分析
        int good = todayReports.stream()
                .filter(r -> !"PROCESS".equals(r.getReportType()))
                .mapToInt(r -> r.getGoodQty() == null ? 0 : r.getGoodQty()).sum();
        int defect = todayReports.stream().mapToInt(r -> r.getDefectQty() == null ? 0 : r.getDefectQty()).sum();
        int scrap = todayReports.stream().mapToInt(r -> r.getScrapQty() == null ? 0 : r.getScrapQty()).sum();

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("todayOutput", good);
        kpi.put("todayDefect", defect + scrap);
        kpi.put("todayYield", good + defect + scrap == 0 ? 0
                : round(good * 100.0 / (good + defect + scrap)));
        kpi.put("wipCount", wipMapper.selectCount(new LambdaQueryWrapper<ProdWip>()
                .notIn(ProdWip::getStatus, MesConst.Wip.FINISHED, MesConst.Wip.SCRAP)));
        kpi.put("runningOrders", workOrderMapper.selectCount(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getStatus, MesConst.Wo.RUNNING)));
        kpi.put("unreadAlarms", alarmService.unreadCount());
        kpi.put("planToday", workOrderMapper.selectList(new LambdaQueryWrapper<ProdWorkOrder>()
                        .in(ProdWorkOrder::getStatus, MesConst.Wo.RUNNING, MesConst.Wo.LINE_OK,
                                MesConst.Wo.KIT_OK, MesConst.Wo.PAUSED))
                .stream().mapToInt(w -> w.getPlanQty() == null ? 0 : w.getPlanQty()).sum());
        kpi.put("deviceStatus", deviceService.deviceStatusSummary());
        kpi.put("fivesOpen", fivesService.stats(30).get("open"));
        kpi.put("fivesOverdue", fivesService.stats(30).get("overdue"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kpi", kpi);
        result.put("alarms", alarmService.unreadTop(8));
        result.put("board", workOrderBoard());
        result.put("trend", productionTrend(7));
        result.put("pareto", qcService.pareto(7, null).get("items"));
        result.put("deviceStatus", deviceService.deviceStatusSummary());
        result.put("oeeTrend", deviceService.oeeTrend(7));
        result.put("dataDate", dataDate.toString());
        result.put("dataIsToday", dataDate.equals(today));
        return result;
    }

    private List<Map<String, Object>> workOrderBoard() {
        List<ProdWorkOrder> orders = workOrderMapper.selectList(new LambdaQueryWrapper<ProdWorkOrder>()
                .ne(ProdWorkOrder::getStatus, MesConst.Wo.CLOSED)
                .orderByDesc(ProdWorkOrder::getCreateTime)
                .last("limit 10"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (ProdWorkOrder wo : orders) {
            int plan = wo.getPlanQty() == null ? 0 : wo.getPlanQty();
            int done = wo.getDoneQty() == null ? 0 : wo.getDoneQty();
            int d = wo.getDefectQty() == null ? 0 : wo.getDefectQty();
            int g = wo.getGoodQty() == null ? 0 : wo.getGoodQty();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("woNo", wo.getWoNo());
            item.put("productName", wo.getProductName());
            item.put("productCode", wo.getProductCode());
            item.put("status", wo.getStatus());
            item.put("planQty", plan);
            item.put("doneQty", done);
            item.put("progress", plan == 0 ? 0 : (int) Math.round(done * 100.0 / plan));
            item.put("defectRate", g + d == 0 ? 0 : round(d * 100.0 / (g + d)));
            list.add(item);
        }
        return list;
    }

    /** 产量与良率趋势 */
    public List<Map<String, Object>> productionTrend(int days) {
        int window = Math.max(days, 1);
        LocalDate to = latestReportDate(null);
        if (to == null) {
            to = LocalDate.now();
        }
        LocalDate from = to.minusDays(window - 1L);
        List<ProdReport> reports = reportMapper.selectList(new LambdaQueryWrapper<ProdReport>()
                .ge(ProdReport::getReportTime, from.atStartOfDay())
                .lt(ProdReport::getReportTime, to.plusDays(1).atStartOfDay())
                .orderByAsc(ProdReport::getReportTime));
        Map<LocalDate, int[]> grouped = new LinkedHashMap<>();
        for (int i = 0; i < window; i++) {
            grouped.put(from.plusDays(i), new int[3]);
        }
        for (ProdReport r : reports) {
            LocalDate d = r.getReportTime().toLocalDate();
            int[] acc = grouped.get(d);
            if (acc == null) {
                continue;
            }
            if (!"PROCESS".equals(r.getReportType())) {
                acc[0] += r.getGoodQty() == null ? 0 : r.getGoodQty();
            }
            acc[1] += r.getDefectQty() == null ? 0 : r.getDefectQty();
            acc[2] += r.getScrapQty() == null ? 0 : r.getScrapQty();
        }
        List<Map<String, Object>> list = new ArrayList<>();
        grouped.forEach((date, acc) -> {
            int total = acc[0] + acc[1] + acc[2];
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", date.toString());
            item.put("good", acc[0]);
            item.put("defect", acc[1] + acc[2]);
            item.put("total", total);
            item.put("yield", total == 0 ? 0 : round(acc[0] * 100.0 / total));
            list.add(item);
        });
        return list;
    }

    /** 各工序良率（找出瓶颈工序） */
    public List<Map<String, Object>> yieldByProcess(String woNo, int days) {
        int window = Math.max(days, 1);
        LocalDate to = latestReportDate(woNo);
        if (to == null) {
            to = LocalDate.now();
        }
        LocalDate from = to.minusDays(window - 1L);
        List<ProdReport> reports = reportMapper.selectList(new LambdaQueryWrapper<ProdReport>()
                .ge(ProdReport::getReportTime, from.atStartOfDay())
                .lt(ProdReport::getReportTime, to.plusDays(1).atStartOfDay())
                .eq(woNo != null && !woNo.isBlank(), ProdReport::getWoNo, woNo));
        Map<String, int[]> grouped = new LinkedHashMap<>();
        for (ProdReport r : reports) {
            String key = r.getProcessCode() == null ? "未标注" : r.getProcessCode();
            int[] acc = grouped.computeIfAbsent(key, k -> new int[3]);
            acc[0] += r.getGoodQty() == null ? 0 : r.getGoodQty();
            acc[1] += r.getDefectQty() == null ? 0 : r.getDefectQty();
            acc[2] += r.getScrapQty() == null ? 0 : r.getScrapQty();
        }
        List<Map<String, Object>> list = new ArrayList<>();
        grouped.forEach((process, acc) -> {
            int total = acc[0] + acc[1] + acc[2];
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("processCode", process);
            item.put("good", acc[0]);
            item.put("defect", acc[1] + acc[2]);
            item.put("total", total);
            item.put("yield", total == 0 ? 0 : round(acc[0] * 100.0 / total));
            list.add(item);
        });
        list.sort((a, b) -> Double.compare((double) a.get("yield"), (double) b.get("yield")));
        return list;
    }

    /** 设备故障 TOP */
    public List<Map<String, Object>> faultRank(int days) {
        return deviceService.faultRank(days);
    }

    /** 工单达成情况 */
    public List<Map<String, Object>> workOrderAchievement(int days) {
        List<ProdWorkOrder> orders = workOrderMapper.selectList(new LambdaQueryWrapper<ProdWorkOrder>()
                .ge(ProdWorkOrder::getCreateTime, LocalDateTime.now().minusDays(days))
                .orderByDesc(ProdWorkOrder::getCreateTime));
        List<Map<String, Object>> list = new ArrayList<>();
        for (ProdWorkOrder wo : orders) {
            int plan = wo.getPlanQty() == null ? 0 : wo.getPlanQty();
            int done = wo.getDoneQty() == null ? 0 : wo.getDoneQty();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("woNo", wo.getWoNo());
            item.put("productCode", wo.getProductCode());
            item.put("status", wo.getStatus());
            item.put("planQty", plan);
            item.put("doneQty", done);
            item.put("goodQty", wo.getGoodQty());
            item.put("defectQty", wo.getDefectQty());
            item.put("achieve", plan == 0 ? 0 : round(done * 100.0 / plan));
            item.put("planEndTime", wo.getPlanEndTime());
            item.put("actualEndTime", wo.getActualEndTime());
            item.put("delay", wo.getPlanEndTime() != null && wo.getActualEndTime() != null
                    && wo.getActualEndTime().isAfter(wo.getPlanEndTime()));
            list.add(item);
        }
        return list;
    }

    /** 导出 CSV（Excel 可直接打开，UTF-8 BOM） */
    public String exportCsv(String type, int days) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        if ("production".equals(type)) {
            sb.append("日期,良品数,不良数,总数,良率(%)\n");
            for (Map<String, Object> item : productionTrend(days)) {
                sb.append(item.get("date")).append(',')
                        .append(item.get("good")).append(',')
                        .append(item.get("defect")).append(',')
                        .append(item.get("total")).append(',')
                        .append(item.get("yield")).append('\n');
            }
        } else if ("process".equals(type)) {
            sb.append("工序,良品数,不良数,总数,良率(%)\n");
            for (Map<String, Object> item : yieldByProcess(null, days)) {
                sb.append(item.get("processCode")).append(',')
                        .append(item.get("good")).append(',')
                        .append(item.get("defect")).append(',')
                        .append(item.get("total")).append(',')
                        .append(item.get("yield")).append('\n');
            }
        } else if ("pareto".equals(type)) {
            sb.append("不良现象,数量,占比(%),累计占比(%)\n");
            for (Map<String, Object> item : (List<Map<String, Object>>) qcService.pareto(days, null).get("items")) {
                sb.append(item.get("name")).append(',')
                        .append(item.get("count")).append(',')
                        .append(item.get("percent")).append(',')
                        .append(item.get("cumulative")).append('\n');
            }
        } else if ("oee".equals(type)) {
            sb.append("日期,稼动率(%),性能(%),良率(%),OEE(%)\n");
            for (Map<String, Object> item : deviceService.oeeTrend(days)) {
                sb.append(item.get("date")).append(',')
                        .append(item.get("availability")).append(',')
                        .append(item.get("performance")).append(',')
                        .append(item.get("quality")).append(',')
                        .append(item.get("oee")).append('\n');
            }
        } else {
            sb.append("工单号,产品,状态,计划数,完成数,良品数,不良数,达成率(%)\n");
            for (Map<String, Object> item : workOrderAchievement(days)) {
                sb.append(item.get("woNo")).append(',')
                        .append(item.get("productCode")).append(',')
                        .append(item.get("status")).append(',')
                        .append(item.get("planQty")).append(',')
                        .append(item.get("doneQty")).append(',')
                        .append(item.get("goodQty")).append(',')
                        .append(item.get("defectQty")).append(',')
                        .append(item.get("achieve")).append('\n');
            }
        }
        return sb.toString();
    }

    /** 未处理故障数（首页提示用） */
    public long openFaultCount() {
        return faultMapper.selectCount(new LambdaQueryWrapper<DeviceFault>()
                .ne(DeviceFault::getStatus, "CLOSED"));
    }

    private double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /** 最近一次有报工的生产日期；生产环境当日有数据时就是当天。 */
    private LocalDate latestReportDate(String woNo) {
        ProdReport last = reportMapper.selectOne(new LambdaQueryWrapper<ProdReport>()
                .eq(woNo != null && !woNo.isBlank(), ProdReport::getWoNo, woNo)
                .orderByDesc(ProdReport::getReportTime)
                .last("limit 1"));
        return last == null || last.getReportTime() == null ? null : last.getReportTime().toLocalDate();
    }
}
