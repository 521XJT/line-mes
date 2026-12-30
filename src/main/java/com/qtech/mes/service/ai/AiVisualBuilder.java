package com.qtech.mes.service.ai;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 把受控工具返回的业务数据整理成前端可直接绘制的可视化描述。
 * 只读取本次实际执行成功的查询结果，不引入新的取数，也不让模型参与计算。
 */
@Component
public class AiVisualBuilder {

    public record ToolSnapshot(String name, Object data) {
    }

    private static final int MAX_VISUALS = 3;
    private static final Map<String, String> TOOL_LABELS = Map.ofEntries(
            Map.entry("get_dashboard", "今日生产总览"), Map.entry("query_work_orders", "工单列表"),
            Map.entry("get_work_order", "工单详情"), Map.entry("trace_product", "产品全链路追溯"),
            Map.entry("query_wip", "在制品列表"), Map.entry("query_yield_by_process", "工序良率"),
            Map.entry("query_defects", "不良记录与柏拉图"), Map.entry("query_alarms", "告警清单"),
            Map.entry("query_devices", "设备与点检保养"), Map.entry("query_spc", "SPC 管制图"),
            Map.entry("query_material_shortage", "物料缺料预警"), Map.entry("query_fives", "5S 整改进展"),
            Map.entry("search_knowledge", "系统知识库"), Map.entry("query_device_health", "设备健康风险"),
            Map.entry("ack_alarm", "确认并关闭告警"), Map.entry("create_check_task", "生成今日点检任务"),
            Map.entry("report_device_fault", "设备报修"), Map.entry("dispose_defect", "不良处置"));
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final Map<String, String> PROCESS_NAMES = Map.ofEntries(
            Map.entry("PCB_MARK", "PCB打标"), Map.entry("BAKE", "烘烤去潮"),
            Map.entry("PRINT", "锡膏印刷"), Map.entry("SPI", "SPI检测"),
            Map.entry("MOUNT", "贴片"), Map.entry("AOI", "AOI检测"),
            Map.entry("XRAY", "X-Ray焊点检测"), Map.entry("PLASMA", "等离子清洗"),
            Map.entry("WIRE_BOND", "焊线（BSOB）"), Map.entry("DISPENSE", "精密点胶"),
            Map.entry("AA", "AA主动对准"), Map.entry("UV", "UV固化"),
            Map.entry("FINAL_QA", "终检"), Map.entry("PACK", "包装入库"));

    public List<Map<String, Object>> build(List<ToolSnapshot> snapshots) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (snapshots == null || snapshots.isEmpty()) {
            return out;
        }
        // 先按工具分组生成候选视觉，再按主题相关度排序。
        // 例如设备健康问题常会伴随 get_dashboard / query_devices，不能让通用总览先占满 3 个位置。
        List<Integer> order = new ArrayList<>();
        List<List<Map<String, Object>>> groups = new ArrayList<>();
        List<Integer> priorities = new ArrayList<>();
        int index = 0;
        for (ToolSnapshot snapshot : snapshots) {
            if (snapshot == null || snapshot.data() == null) {
                continue;
            }
            List<Map<String, Object>> visuals = buildOne(snapshot.name(), snapshot.data());
            if (!visuals.isEmpty()) {
                order.add(index++);
                groups.add(visuals);
                priorities.add(visualPriority(snapshot.name()));
            }
        }
        order.sort((a, b) -> Integer.compare(priorities.get(b), priorities.get(a)));
        for (Integer i : order) {
            for (Map<String, Object> visual : groups.get(i)) {
                if (out.size() < MAX_VISUALS) {
                    out.add(visual);
                }
            }
        }
        return out;
    }

    private int visualPriority(String name) {
        if (name == null) {
            return 0;
        }
        return switch (name) {
            case "query_device_health" -> 100;
            case "query_yield_by_process", "query_spc", "query_defects", "trace_product",
                 "get_work_order", "query_work_orders", "query_wip",
                 "query_material_shortage", "query_fives" -> 80;
            case "query_devices" -> 60;
            case "query_alarms" -> 40;
            case "get_dashboard" -> 10;
            default -> 50;
        };
    }

    private List<Map<String, Object>> buildOne(String name, Object data) {
        if (data == null) {
            return List.of();
        }
        if (data instanceof Map<?, ?> map && map.containsKey("error")) {
            return List.of();
        }
        if (data instanceof List<?> list && list.isEmpty()) {
            return List.of();
        }
        if (name == null) {
            return List.of();
        }
        return switch (name) {
            case "get_dashboard" -> dashboard(data);
            case "query_work_orders" -> workOrders(data);
            case "get_work_order" -> workOrder(data);
            case "trace_product" -> trace(data);
            case "query_wip" -> wip(data);
            case "query_yield_by_process" -> yieldByProcess(data);
            case "query_defects" -> defects(data);
            case "query_alarms" -> alarms(data);
            case "query_devices" -> devices(data);
            case "query_spc" -> spc(data);
            case "query_material_shortage" -> materialShortage(data);
            case "query_fives" -> fives(data);
            case "query_device_health" -> deviceHealth(data);
            default -> List.of();
        };
    }

    // ------------------------------------------------------------ 业务数据 → 图表 --

    private List<Map<String, Object>> dashboard(Object data) {
        Map<String, Object> d = asMap(data);
        Map<String, Object> kpi = asMap(d.get("kpi"));
        Map<String, Object> dev = asMap(d.get("deviceStatus"));
        List<Map<String, Object>> out = new ArrayList<>();
        if (!kpi.isEmpty()) {
            Map<String, Object> k = visual("kpi", "生产总览", "full");
            List<Map<String, Object>> items = new ArrayList<>();
            items.add(metric("最近产量", kpi.get("todayOutput"), "台", "green",
                    "不良 " + text(kpi.get("todayDefect")) + " 台 · 良率 " + text(kpi.get("todayYield")) + "%"));
            items.add(metric("良率", kpi.get("todayYield"), "%", "blue", "良品 / 总产出"));
            items.add(metric("在制 WIP", kpi.get("wipCount"), "台", "violet",
                    "在产工单 " + text(kpi.get("runningOrders")) + " 个"));
            items.add(metric("未处理告警", kpi.get("unreadAlarms"), "条", "amber",
                    "5S 待办 " + text(kpi.get("fivesOpen")) + " 条"));
            k.put("items", items);
            out.add(k);
        }
        if (!dev.isEmpty()) {
            out.add(donutVisual("设备状态分布", dev, "half"));
        }
        List<Map<String, Object>> board = asMapList(d.get("workOrderBoard"));
        if (!board.isEmpty()) {
            Map<String, Object> v = visual("progress", "工单完成进度", "half");
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map<String, Object> wo : board) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("label", text(wo.get("woNo")));
                row.put("sub", text(wo.get("productName")) + " · 不良率 " + text(wo.get("defectRate")) + "%");
                row.put("display", text(wo.get("doneQty")) + " / " + text(wo.get("planQty"))
                        + " · " + text(wo.get("progress")) + "%");
                row.put("value", num(wo.get("progress")));
                row.put("tone", "blue");
                rows.add(row);
            }
            v.put("items", rows);
            out.add(v);
        }
        return out;
    }

    private List<Map<String, Object>> workOrders(Object data) {
        List<Map<String, Object>> list = asMapList(data);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("table", "工单列表", "full");
        v.put("subtitle", "共 " + list.size() + " 条");
        v.put("columns", List.of("工单 / 产品", "状态", "完成进度", "不良率"));
        List<List<Map<String, Object>>> rows = new ArrayList<>();
        for (Map<String, Object> wo : list) {
            List<Map<String, Object>> cells = new ArrayList<>();
            cells.add(cellWithSub(text(wo.get("woNo")), text(wo.get("product"))));
            cells.add(tagCell(woStatus(wo.get("status")), woStatusTone(wo.get("status"))));
            cells.add(barCell(text(wo.get("doneQty")) + " / " + text(wo.get("planQty"))
                    + "（" + text(wo.get("progress")) + "%）", (int) num(wo.get("progress")), "blue"));
            double rate = num(wo.get("defectRate"));
            cells.add(tagCell(rate + "%", rate > 5 ? "red" : (rate > 3 ? "amber" : "green")));
            rows.add(cells);
        }
        v.put("rows", rows);
        return List.of(v);
    }

    private List<Map<String, Object>> workOrder(Object data) {
        Map<String, Object> wo = asMap(data);
        if (wo.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> k = visual("kpi", "工单 " + text(wo.get("woNo")), "full");
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(metric("计划", wo.get("planQty"), "台", "blue", woStatus(wo.get("status"))));
        double woProgress = num(wo.get("doneQty")) * 100.0 / Math.max(1, num(wo.get("planQty")));
        items.add(metric("完成", wo.get("doneQty"), "台", "green", "完成率 " + Math.round(woProgress) + "%"));
        items.add(metric("良品 / 不良", text(wo.get("goodQty")) + " / " + text(wo.get("defectQty")), "台", "amber", "报废 " + text(wo.get("scrapQty"), "0") + " 台"));
        items.add(metric("齐套校验", wo.get("kitCheckResult"), "", "violet", text(wo.get("product"))));
        k.put("items", items);
        out.add(k);
        Map<String, Object> p = visual("progress", "完工进度", "full");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("label", text(wo.get("product")));
        row.put("sub", "程序版本 " + text(wo.get("programVersion")) + " · 客户 " + text(wo.get("customer")));
        row.put("display", text(wo.get("doneQty")) + " / " + text(wo.get("planQty")) + " · " + Math.round(woProgress) + "%");
        row.put("value", woProgress);
        row.put("tone", "green");
        p.put("items", List.of(row));
        out.add(p);
        return out;
    }

    private List<Map<String, Object>> trace(Object data) {
        Map<String, Object> t = asMap(data);
        if (t.isEmpty() || t.get("sn") == null) {
            return List.of();
        }
        Map<String, Object> v = visual("trace", "制造履历 · " + text(t.get("sn")), "full");
        v.put("sn", t.get("sn"));
        v.put("status", t.get("status"));
        v.put("progress", t.get("progress"));
        v.put("conclusion", t.get("conclusion"));
        List<Map<String, Object>> steps = new ArrayList<>();
        for (Map<String, Object> log : asMapList(t.get("processLogs"))) {
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("seq", log.get("seq"));
            step.put("name", log.get("process"));
            step.put("result", log.get("result"));
            step.put("operator", log.get("operator"));
            step.put("device", log.get("device"));
            steps.add(step);
        }
        v.put("steps", steps);
        List<Map<String, Object>> materials = new ArrayList<>();
        for (Map<String, Object> m : asMapList(t.get("materials"))) {
            Map<String, Object> mat = new LinkedHashMap<>();
            mat.put("name", m.get("materialName"));
            mat.put("batch", m.get("batch"));
            materials.add(mat);
        }
        v.put("materials", materials);
        v.put("defects", asMapList(t.get("defects")));
        v.put("inspectionCount", asMapList(t.get("inspections")).size());
        return List.of(v);
    }

    private List<Map<String, Object>> wip(Object data) {
        List<Map<String, Object>> list = asMapList(data);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("table", "在制品列表", "full");
        v.put("subtitle", "共 " + list.size() + " 台");
        // 仅保留关键列，避免在对话卡片里出现过宽的表格。
        v.put("columns", List.of("产品 SN / 工单", "当前工序", "进度", "状态"));
        List<List<Map<String, Object>>> compact = new ArrayList<>();
        for (Map<String, Object> w : list) {
            List<Map<String, Object>> cells = new ArrayList<>();
            cells.add(cellWithSub(text(w.get("sn")), text(w.get("workOrder"))));
            cells.add(cell(text(w.get("currentProcess"))));
            cells.add(barCell(text(w.get("progress")), progressPercent(text(w.get("progress"))), "blue"));
            cells.add(tagCell(text(w.get("status")), "amber"));
            compact.add(cells);
        }
        v.put("rows", compact);
        return List.of(v);
    }

    private List<Map<String, Object>> yieldByProcess(Object data) {
        List<Map<String, Object>> list = asMapList(data);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("bar", "工序良率", "full");
        v.put("subtitle", "按最近 7 个报工日汇总 · 单位 %");
        List<String> labels = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        List<String> colors = new ArrayList<>();
        for (Map<String, Object> r : list) {
            labels.add(processName(text(r.get("processCode"))));
            double y = num(r.get("yield"));
            values.add(Math.round(y * 10) / 10.0);
            colors.add(y >= 95 ? "#17b26a" : (y >= 90 ? "#f4a017" : "#e5484d"));
        }
        v.put("labels", labels);
        v.put("values", values);
        v.put("colors", colors);
        v.put("unit", "%");
        return List.of(v);
    }

    private List<Map<String, Object>> defects(Object data) {
        Map<String, Object> d = asMap(data);
        List<Map<String, Object>> top = asMapList(d.get("topDefects"));
        List<Map<String, Object>> out = new ArrayList<>();
        if (!top.isEmpty()) {
            Map<String, Object> v = visual("pareto", "不良柏拉图", "full");
            v.put("subtitle", "累计 " + text(d.get("totalDefectQty")) + " 件 · 红色为 TOP 3");
            v.put("unit", "件");
            v.put("items", top);
            out.add(v);
        }
        List<Map<String, Object>> byProcess = asMapList(d.get("byProcess"));
        if (!byProcess.isEmpty()) {
            Map<String, Object> v = visual("bar", "不良发生工序分布", "full");
            List<String> labels = new ArrayList<>();
            List<Object> values = new ArrayList<>();
            List<String> colors = new ArrayList<>();
            for (Map<String, Object> p : byProcess) {
                labels.add(processName(text(p.get("processCode"))));
                values.add(p.get("count") == null ? 0 : p.get("count"));
                colors.add("#1fa9e6");
            }
            v.put("labels", labels);
            v.put("values", values);
            v.put("colors", colors);
            v.put("unit", " 件");
            out.add(v);
        }
        return out;
    }

    private List<Map<String, Object>> alarms(Object data) {
        List<Map<String, Object>> list = asMapList(data);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("table", "告警清单", "full");
        v.put("subtitle", "共 " + list.size() + " 条");
        v.put("columns", List.of("等级", "告警内容", "类型", "时间"));
        List<List<Map<String, Object>>> rows = new ArrayList<>();
        for (Map<String, Object> a : list) {
            List<Map<String, Object>> cells = new ArrayList<>();
            cells.add(tagCell(levelText(a.get("level")), levelTone(a.get("level"))));
            cells.add(cellWithSub(text(a.get("title")), text(a.get("content"))));
            cells.add(cell(text(a.get("type"))));
            cells.add(cell(timeText(a.get("time"))));
            rows.add(cells);
        }
        v.put("rows", rows);
        return List.of(v);
    }

    private List<Map<String, Object>> devices(Object data) {
        Map<String, Object> d = asMap(data);
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> summary = asMap(d.get("summary"));
        if (!summary.isEmpty()) {
            Map<String, Object> k = visual("kpi", "设备状态", "full");
            List<Map<String, Object>> items = new ArrayList<>();
            items.add(metric("设备总数", summary.get("total"), "台", "blue", "在册设备"));
            items.add(metric("运行中", summary.get("running"), "台", "green", "在线运行"));
            items.add(metric("故障", summary.get("fault"), "台", "red", "待处理"));
            items.add(metric("停机", summary.get("stop"), "台", "gray", "未运行"));
            k.put("items", items);
            out.add(k);
            out.add(donutVisual("设备状态分布", summary, "full"));
        }
        List<Map<String, Object>> trend = asMapList(d.get("oeeTrend"));
        if (!trend.isEmpty()) {
            Map<String, Object> v = visual("line", "近 7 日 OEE 趋势", "full");
            v.put("subtitle", "OEE / 稼动率 / 良率（%）");
            List<String> labels = new ArrayList<>();
            List<Double> oee = new ArrayList<>();
            List<Double> availability = new ArrayList<>();
            List<Double> quality = new ArrayList<>();
            for (Map<String, Object> t : trend) {
                labels.add(shortDate(text(t.get("date"))));
                oee.add(round1(num(t.get("oee")) * 100));
                availability.add(round1(num(t.get("availability")) * 100));
                quality.add(round1(num(t.get("quality")) * 100));
            }
            v.put("labels", labels);
            List<Map<String, Object>> series = new ArrayList<>();
            series.add(series("OEE", oee, "#1fa9e6", true));
            series.add(series("稼动率", availability, "#17b26a", false));
            series.add(series("良率", quality, "#f4a017", false));
            v.put("series", series);
            v.put("unit", "%");
            v.put("height", 210);
            out.add(v);
        }
        return out;
    }

    private List<Map<String, Object>> spc(Object data) {
        if (data instanceof List<?> raw) {
            List<Map<String, Object>> list = asMapList(raw);
            if (list.isEmpty()) {
                return List.of();
            }
            List<Map<String, Object>> out = new ArrayList<>();
            Map<String, Object> v = visual("bar", "SPC 过程能力 Cpk", "full");
            List<String> labels = new ArrayList<>();
            List<Object> values = new ArrayList<>();
            List<String> colors = new ArrayList<>();
            List<List<Map<String, Object>>> rows = new ArrayList<>();
            for (Map<String, Object> c : list) {
                double cpk = num(c.get("cpk"));
                labels.add(text(c.get("paramName")));
                values.add(round2(cpk));
                colors.add(cpk >= 1.33 ? "#17b26a" : (cpk >= 1.0 ? "#f4a017" : "#e5484d"));
                List<Map<String, Object>> cells = new ArrayList<>();
                cells.add(cellWithSub(text(c.get("paramName")), text(c.get("paramCode"))));
                cells.add(cell(text(c.get("cl"))));
                cells.add(cell(text(c.get("ucl")) + " / " + text(c.get("lcl"))));
                cells.add(tagCell(round2(cpk), cpk >= 1.33 ? "green" : (cpk >= 1.0 ? "amber" : "red")));
                cells.add(tagCell(text(c.get("violationCount"), "0") + " 点", num(c.get("violationCount")) > 0 ? "amber" : "green"));
                rows.add(cells);
            }
            v.put("labels", labels);
            v.put("values", values);
            v.put("colors", colors);
            out.add(v);
            Map<String, Object> table = visual("table", "SPC 关键参数", "full");
            table.put("columns", List.of("参数", "CL", "UCL / LCL", "Cpk", "判异点"));
            table.put("rows", rows);
            out.add(table);
            return out;
        }
        Map<String, Object> chart = asMap(data);
        if (chart.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("spc", "SPC 管制图 · " + text(chart.get("paramName")), "full");
        v.put("subtitle", "参数 " + text(chart.get("paramCode")) + " · CL/ UCL/ LCL 与判异点");
        v.put("chart", chart);
        return List.of(v);
    }

    private List<Map<String, Object>> materialShortage(Object data) {
        List<Map<String, Object>> list = asMapList(data);
        if (list.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("table", "物料缺料预警", "full");
        v.put("subtitle", "共 " + list.size() + " 项低于安全库存");
        v.put("columns", List.of("物料", "当前库存 / 安全库存", "缺口", "风险"));
        List<List<Map<String, Object>>> rows = new ArrayList<>();
        for (Map<String, Object> m : list) {
            double stock = num(m.get("stockQty"));
            double safety = num(m.get("safetyStock"));
            double gap = Math.max(0, safety - stock);
            int pct = safety <= 0 ? 0 : (int) Math.min(100, Math.round(stock * 100 / safety));
            List<Map<String, Object>> cells = new ArrayList<>();
            cells.add(cellWithSub(text(m.get("materialName")), text(m.get("materialCode"))));
            cells.add(barCell(fmt(stock) + " / " + fmt(safety), pct, gap > 0 ? "red" : "green"));
            cells.add(cell(fmt(gap)));
            cells.add(tagCell(gap > 0 ? "缺料" : "充足", gap > 0 ? "red" : "green"));
            rows.add(cells);
        }
        v.put("rows", rows);
        return List.of(v);
    }

    private List<Map<String, Object>> fives(Object data) {
        Map<String, Object> d = asMap(data);
        Map<String, Object> stats = asMap(d.get("stats"));
        if (stats.isEmpty()) {
            return List.of();
        }
        Map<String, Object> k = visual("kpi", "5S 整改进展", "full");
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(metric("近 30 天", stats.get("total"), "项", "blue", "发现问题"));
        items.add(metric("已闭环", stats.get("closed"), "项", "green", "整改完成"));
        items.add(metric("待处理", stats.get("open"), "项", "amber", "整改中 / 待整改"));
        items.add(metric("逾期", stats.get("overdue"), "项", "red", "超过期限"));
        k.put("items", items);
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(k);
        List<Map<String, Object>> recent = asMapList(d.get("recent"));
        if (!recent.isEmpty()) {
            Map<String, Object> v = visual("table", "近期 5S 问题", "full");
            v.put("columns", List.of("区域 / 类型", "问题描述", "责任人", "状态"));
            List<List<Map<String, Object>>> rows = new ArrayList<>();
            for (Map<String, Object> r : recent) {
                List<Map<String, Object>> cells = new ArrayList<>();
                cells.add(cellWithSub(text(r.get("area")), text(r.get("type"))));
                cells.add(cell(text(r.get("description"))));
                cells.add(cell(text(r.get("owner"))));
                cells.add(tagCell(text(r.get("status")), "amber"));
                rows.add(cells);
            }
            v.put("rows", rows);
            out.add(v);
        }
        return out;
    }

    private List<Map<String, Object>> deviceHealth(Object data) {
        Map<String, Object> d = asMap(data);
        List<Map<String, Object>> items = asMapList(d.get("items"));
        if (items.isEmpty()) {
            return List.of();
        }
        Map<String, Object> v = visual("risk", "设备健康风险排名", "full");
        v.put("subtitle", text(d.get("window")));
        v.put("asOf", d.get("asOf"));
        v.put("dataNote", d.get("dataNote"));
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> it : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", it.get("deviceName"));
            row.put("code", it.get("deviceCode"));
            row.put("type", it.get("deviceType"));
            row.put("score", it.get("riskScore"));
            row.put("level", it.get("level"));
            row.put("sampleCount", it.get("sampleCount"));
            row.put("advice", it.get("advice"));
            List<Map<String, Object>> factors = new ArrayList<>();
            for (Map<String, Object> f : asMapList(it.get("factors"))) {
                Map<String, Object> fm = new LinkedHashMap<>();
                fm.put("name", f.get("name"));
                fm.put("value", f.get("value"));
                fm.put("weight", f.get("weight"));
                fm.put("contribution", f.get("contribution"));
                factors.add(fm);
            }
            row.put("factors", factors);
            list.add(row);
        }
        v.put("items", list);
        v.put("skipped", asMapList(d.get("skipped")));
        return List.of(v);
    }

    // ------------------------------------------------------------ 证据链 --

    /**
     * 依据链只使用本次实际执行成功的查询快照：回答依据什么工具、查到了多少样本、
     * 时间窗口与数据新鲜度如何、口径限制是什么。模型不参与生成这些字段。
     */
    public List<Map<String, Object>> buildEvidence(List<ToolSnapshot> snapshots) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (snapshots == null || snapshots.isEmpty()) {
            return out;
        }
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (ToolSnapshot snapshot : snapshots) {
            if (snapshot == null || snapshot.data() == null) {
                continue;
            }
            if (snapshot.data() instanceof Map<?, ?> m && m.containsKey("error")) {
                continue;
            }
            Map<String, Object> ev = evidenceOne(snapshot.name(), snapshot.data());
            if (ev == null) {
                continue;
            }
            String key = snapshot.name() + "|" + ev.get("summary");
            if (seen.add(key)) {
                out.add(ev);
            }
        }
        return out;
    }

    private Map<String, Object> evidenceOne(String name, Object data) {
        if (name == null) {
            return null;
        }
        Map<String, Object> d = data instanceof Map<?, ?> ? asMap(data) : Map.of();
        // 列表型快照（如 query_spc 的多参数概览）：取各参数统计日期的最早/最晚值作为证据窗口
        if (data instanceof List<?> rawList && !rawList.isEmpty()) {
            String minFrom = "";
            String maxAsOf = "";
            for (Object o : rawList) {
                Map<String, Object> it = asMap(o);
                String from = text(it.get("from"));
                String a = text(it.get("asOf"));
                if (!from.isBlank() && (minFrom.isBlank() || from.compareTo(minFrom) < 0)) {
                    minFrom = from;
                }
                if (!a.isBlank() && (maxAsOf.isBlank() || a.compareTo(maxAsOf) > 0)) {
                    maxAsOf = a;
                }
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            if (!minFrom.isBlank()) {
                meta.put("from", minFrom);
            }
            if (!maxAsOf.isBlank()) {
                meta.put("asOf", maxAsOf);
            }
            d = meta;
        }
        String asOf = pickFirst(d, "asOf", "dataDate", "statDate", "date", "to", "endDate");
        if (asOf.isBlank()) {
            List<Map<String, Object>> trend = asMapList(d.get("oeeTrend"));
            if (!trend.isEmpty()) {
                asOf = text(trend.get(trend.size() - 1).get("date"));
            }
        }
        String scope = text(d.get("window"));
        if (scope.isBlank() && d.get("from") != null && d.get("to") != null) {
            scope = text(d.get("from")) + " ~ " + text(d.get("to"));
        }
        if (scope.isBlank() && d.get("from") != null && !asOf.isBlank() && !"get_dashboard".equals(name)) {
            scope = text(d.get("from")) + " ~ " + asOf;
        }
        if (scope.isBlank() && "query_defects".equals(name) && d.get("windowDays") != null) {
            scope = "近 " + text(d.get("windowDays")) + " 天";
        }
        if (scope.isBlank()) {
            scope = "本次查询";
        }
        String freshness = "";
        if (d.get("dataIsToday") instanceof Boolean today) {
            freshness = today ? "当日数据" : "历史数据";
        }
        if (d.get("dataLagDays") != null) {
            int lag = (int) num(d.get("dataLagDays"));
            if (lag > 0) {
                freshness = "数据滞后 " + lag + " 天";
            }
        }
        if (freshness.isBlank()) {
            freshness = asOf.isBlank() ? "实时查询" : "截至 " + asOf;
        }

        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("tool", name);
        ev.put("label", TOOL_LABELS.getOrDefault(name, name));
        ev.put("asOf", asOf);
        ev.put("freshness", freshness);
        ev.put("scope", scope);
        ev.put("summary", evidenceSummary(name, data, d));
        ev.put("note", text(d.get("dataNote")));
        if (d.get("dataLagDays") != null) {
            ev.put("dataLagDays", d.get("dataLagDays"));
        }
        return ev;
    }

    private String pickFirst(Map<String, Object> d, String... keys) {
        for (String key : keys) {
            Object v = d.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return text(v);
            }
        }
        return "";
    }

    private String evidenceSummary(String name, Object data, Map<String, Object> d) {
        return switch (name) {
            case "get_dashboard" -> {
                Map<String, Object> k = asMap(d.get("kpi"));
                yield "产量 " + text(k.get("todayOutput"), "—") + " 台 · 良率 " + text(k.get("todayYield"), "—")
                        + "% · 在制 " + text(k.get("wipCount"), "—") + " 台";
            }
            case "query_work_orders" -> asMapList(data).size() + " 个工单";
            case "get_work_order" -> "工单 " + text(d.get("woNo"), "—") + " · 完成 "
                    + text(d.get("doneQty"), "0") + "/" + text(d.get("planQty"), "0")
                    + " · 齐套 " + text(d.get("kitCheckResult"), "—");
            case "trace_product" -> "SN " + text(d.get("sn"), "—") + " · 工序 "
                    + asMapList(d.get("processLogs")).size() + " 道 · 物料批次 "
                    + asMapList(d.get("materials")).size() + " 项 · 检测 "
                    + asMapList(d.get("inspections")).size() + " 次";
            case "query_wip" -> asMapList(data).size() + " 台在制";
            case "query_yield_by_process" -> asMapList(data).size() + " 道工序";
            case "query_defects" -> "不良 " + text(d.get("totalDefectQty"), "0") + " 件 · "
                    + asMapList(d.get("topDefects")).size() + " 类 · "
                    + asMapList(d.get("byProcess")).size() + " 个工序";
            case "query_alarms" -> asMapList(data).size() + " 条告警";
            case "query_devices" -> {
                Map<String, Object> s = asMap(d.get("summary"));
                yield "设备 " + text(s.get("total"), "0") + " 台（运行 " + text(s.get("running"), "0")
                        + " / 故障 " + text(s.get("fault"), "0") + "） · 未闭环故障 "
                        + asMapList(d.get("openFaults")).size() + " 条";
            }
            case "query_spc" -> {
                if (data instanceof List<?> list) {
                    yield list.size() + " 个参数";
                }
                yield "参数 " + text(d.get("paramName"), "—") + " · 判异 "
                        + text(d.get("violationCount"), "—") + " 点";
            }
            case "query_material_shortage" -> asMapList(data).size() + " 项低于安全库存";
            case "query_fives" -> {
                Map<String, Object> st = asMap(d.get("stats"));
                yield "5S " + text(st.get("total"), "0") + " 项 · 待处理 " + text(st.get("open"), "0")
                        + " · 逾期 " + text(st.get("overdue"), "0");
            }
            case "query_device_health" -> {
                List<Map<String, Object>> items = asMapList(d.get("items"));
                Map<String, Object> top = items.isEmpty() ? Map.of() : items.get(0);
                yield "设备 " + items.size() + " 台 · 最高 " + text(top.get("deviceCode"), "—")
                        + " 风险 " + text(top.get("riskScore"), "—") + " 档";
            }
            case "search_knowledge" -> data instanceof List<?> list ? "命中 " + list.size() + " 条知识" : "系统内置知识";
            default -> "已返回查询结果";
        };
    }

    // ------------------------------------------------------------ 小工具 --

    private Map<String, Object> visual(String type, String title, String span) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("type", type);
        v.put("title", title);
        v.put("span", span);
        return v;
    }

    private Map<String, Object> metric(String label, Object value, String unit, String tone, String hint) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("value", value == null ? "—" : String.valueOf(value));
        m.put("unit", unit == null ? "" : unit);
        m.put("tone", tone == null ? "blue" : tone);
        m.put("hint", hint == null ? "" : hint);
        return m;
    }

    private Map<String, Object> donutVisual(String title, Map<String, Object> summary, String span) {
        Map<String, Object> v = visual("donut", title, span);
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(donutItem("运行中", summary.get("running"), "#17b26a"));
        items.add(donutItem("故障", summary.get("fault"), "#e5484d"));
        items.add(donutItem("停机", summary.get("stop"), "#97a5b8"));
        v.put("items", items);
        v.put("centerLabel", "设备总数");
        v.put("centerValue", summary.get("total") == null ? 0 : summary.get("total"));
        return v;
    }

    private Map<String, Object> donutItem(String name, Object value, String color) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("value", num(value));
        m.put("color", color);
        return m;
    }

    private Map<String, Object> series(String name, List<Double> data, String color, boolean area) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("data", data);
        m.put("color", color);
        m.put("area", area);
        return m;
    }

    private Map<String, Object> cell(Object text) {
        return cellWithSub(text, null);
    }

    private Map<String, Object> cellWithSub(Object text, Object sub) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("text", text == null ? "—" : String.valueOf(text));
        if (sub != null && !String.valueOf(sub).isBlank()) {
            c.put("sub", String.valueOf(sub));
        }
        return c;
    }

    private Map<String, Object> tagCell(Object text, String tone) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("text", text == null ? "—" : String.valueOf(text));
        c.put("tone", tone == null ? "gray" : tone);
        return c;
    }

    private Map<String, Object> barCell(Object text, int percent, String tone) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("text", text == null ? "—" : String.valueOf(text));
        c.put("bar", Math.max(0, Math.min(100, percent)));
        c.put("tone", tone == null ? "blue" : tone);
        return c;
    }

    private Map<String, Object> asMap(Object o) {
        if (o instanceof Map<?, ?> m) {
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) m;
            return cast;
        }
        return Map.of();
    }

    private List<Map<String, Object>> asMapList(Object o) {
        if (!(o instanceof List<?> l)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object x : l) {
            if (x instanceof Map<?, ?> m) {
                @SuppressWarnings("unchecked")
                Map<String, Object> cast = (Map<String, Object>) m;
                out.add(cast);
            }
        }
        return out;
    }

    private String text(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private String text(Object v, String def) {
        return v == null ? def : String.valueOf(v);
    }

    private double num(Object v) {
        return num(v, 0);
    }

    private double num(Object v, double def) {
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (Exception e) {
            return def;
        }
    }

    private double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.0001) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.format(Locale.US, "%.1f", v);
    }

    private String shortDate(String date) {
        return date != null && date.length() >= 10 ? date.substring(5, 10) : date;
    }

    private String timeText(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof LocalDateTime dt) {
            return dt.format(TIME_FMT);
        }
        if (v instanceof LocalDate d) {
            return d.toString();
        }
        return String.valueOf(v).replace('T', ' ').replaceAll(":\\d\\d(\\.\\d+)?$", "");
    }

    private int progressPercent(String progress) {
        if (progress == null || progress.isBlank()) {
            return 0;
        }
        String[] parts = progress.split("/");
        if (parts.length != 2) {
            return 0;
        }
        try {
            double a = Double.parseDouble(parts[0].trim());
            double b = Double.parseDouble(parts[1].trim());
            return b <= 0 ? 0 : (int) Math.round(Math.min(100, a * 100 / b));
        } catch (Exception e) {
            return 0;
        }
    }

    private String processName(String code) {
        return PROCESS_NAMES.getOrDefault(code, code == null ? "" : code);
    }

    private String woStatus(Object status) {
        String s = String.valueOf(status);
        return switch (s) {
            case "CREATED" -> "已创建";
            case "KIT_OK" -> "齐套通过";
            case "LINE_OK" -> "待开工";
            case "RUNNING" -> "生产中";
            case "PAUSED" -> "已暂停";
            case "CLOSED" -> "已完成";
            default -> s;
        };
    }

    private String woStatusTone(Object status) {
        String s = String.valueOf(status);
        return switch (s) {
            case "RUNNING" -> "green";
            case "KIT_OK", "LINE_OK" -> "blue";
            case "PAUSED" -> "amber";
            case "CLOSED" -> "gray";
            default -> "violet";
        };
    }

    private String levelText(Object level) {
        String s = String.valueOf(level).toUpperCase(Locale.ROOT);
        return switch (s) {
            case "HIGH" -> "高";
            case "MIDDLE", "MEDIUM" -> "中";
            case "LOW" -> "低";
            default -> String.valueOf(level);
        };
    }

    private String levelTone(Object level) {
        String s = String.valueOf(level).toUpperCase(Locale.ROOT);
        return s.startsWith("HIGH") ? "red" : (s.startsWith("MID") ? "amber" : "blue");
    }
}
