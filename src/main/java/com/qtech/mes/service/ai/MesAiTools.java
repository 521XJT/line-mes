package com.qtech.mes.service.ai;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.DeviceMaintain;
import com.qtech.mes.entity.FivesIssue;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.entity.QcInspect;
import com.qtech.mes.entity.SysAlarm;
import com.qtech.mes.security.UserContext;
import com.qtech.mes.service.AlarmService;
import com.qtech.mes.service.DeviceService;
import com.qtech.mes.service.FivesService;
import com.qtech.mes.service.MaterialService;
import com.qtech.mes.service.QcService;
import com.qtech.mes.service.ReportService;
import com.qtech.mes.service.TraceService;
import com.qtech.mes.service.WipService;
import com.qtech.mes.service.WorkOrderService;
import com.qtech.mes.service.ai.agent.AiCapabilityRegistry;
import com.qtech.mes.service.ai.health.DeviceHealthService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 提供给 AI 的"系统工具集"：把 MES 的查询能力包装成大模型可调用的函数。
 *
 * 这样助手不是"凭空回答"，而是先查系统真实数据再作答，例如问"今天产量多少"、
 * "这个二维码的履历"、"哪个工序良率最低"，答案里的数字都来自数据库。
 * 出于安全考虑，这里只提供只读查询，助手不能直接修改生产数据。
 */
@Service
@RequiredArgsConstructor
public class MesAiTools {

    private final ReportService reportService;
    private final WorkOrderService workOrderService;
    private final WipService wipService;
    private final TraceService traceService;
    private final QcService qcService;
    private final DeviceService deviceService;
    private final MaterialService materialService;
    private final FivesService fivesService;
    private final AlarmService alarmService;
    private final AiKnowledgeBase knowledgeBase;
    private final DeviceHealthService deviceHealthService;
    private final AiCapabilityRegistry registry;

    /**
     * 工具清单（OpenAI function calling 格式），按角色过滤：
     * 模型只会看到当前登录角色被授权的能力，越权能力不会出现在 tools 里。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> definitions(String role) {
        List<Map<String, Object>> tools = new ArrayList<>();
        tools.add(fn("get_dashboard", "查询今日生产总览：今日产量、不良数、良率、在制品数量、在产工单、未处理告警、设备运行状态、各工单实时进度。",
                props(), list()));
        tools.add(fn("query_work_orders", "查询生产工单列表（含计划数、完成数、进度、不良率、状态）。",
                props(p("status", "string", "工单状态过滤：CREATED/KIT_OK/LINE_OK/RUNNING/PAUSED/CLOSED，可省略"),
                        p("limit", "integer", "返回条数，默认 10")),
                list()));
        tools.add(fn("get_work_order", "按工单号查询工单详情：产品、计划产量、完成/良品/不良数、程序版本、齐套校验结果、开工与计划完工时间。",
                props(p("woNo", "string", "工单号，例如 WO20260925002")), list("woNo")));
        tools.add(fn("trace_product", "产品全链路追溯：输入产品二维码，返回所属工单、每道工序的操作人/设备/时间/判定、使用的物料批次、检测记录、不良与返修记录以及追溯结论。",
                props(p("sn", "string", "产品二维码，例如 WO20260925002-00077")), list("sn")));
        tools.add(fn("query_wip", "查询在制品列表（当前工序、状态、进度）。",
                props(p("status", "string", "状态过滤：WAITING/PROCESSING/DEFECT/REPAIR/SCRAP/FINISHED，可省略"),
                        p("limit", "integer", "返回条数，默认 10")),
                list()));
        tools.add(fn("query_yield_by_process", "统计各工序良率（按良率升序），用于找出瓶颈工序。",
                props(p("days", "integer", "统计天数，默认 7"),
                        p("woNo", "string", "只统计某个工单，可省略")), list()));
        tools.add(fn("query_defects", "查询不良记录与不良现象排行（柏拉图 TOP 数据）。",
                props(p("days", "integer", "统计天数，默认 7"),
                        p("status", "string", "状态过滤：OPEN/HANDLING/CLOSED，可省略"),
                        p("limit", "integer", "明细返回条数，默认 10")), list()));
        tools.add(fn("query_alarms", "查询告警清单：设备故障、保养到期、点检未完成、不良率突升、防错拦截、SPC 超规、工序时效超期、5S 逾期。",
                props(p("status", "string", "状态过滤：UNREAD/READ/HANDLED，可省略"),
                        p("limit", "integer", "返回条数，默认 10")), list()));
        tools.add(fn("query_devices", "查询设备情况：设备总数与运行/故障/停机数量、待点检任务、待保养任务、未闭环故障单。",
                props(), list()));
        tools.add(fn("query_spc", "查询 SPC 管制图摘要：中心线 CL、控制限 UCL/LCL、Cpk 过程能力与判异点。不传参数则返回关键参数概览。",
                props(p("paramCode", "string", "参数编码，如 WB_PULL 金线拉力、WB_TEMP 焊接温度、PLASMA_ANGLE 水滴角、AA_CPS、MOUNT_VAC；可省略")),
                list()));
        tools.add(fn("query_material_shortage", "查询低于安全库存的物料清单（缺料预警）。", props(), list()));
        tools.add(fn("query_fives", "查询 5S 问题整改进展与逾期统计。",
                props(p("status", "string", "状态过滤：REPORTED/ASSIGNED/SUBMITTED/REVIEWED/REJECTED/CLOSED，可省略")),
                list()));
        tools.add(fn("search_knowledge", "检索系统操作手册与产线工艺知识库（工单、换线、过站、追溯、品质、设备、5S、SPC、等离子清洗、焊线、AA 等）。",
                props(p("query", "string", "检索问题，例如 换线校验怎么做")), list("query")));
        tools.add(fn("query_device_health", "设备健康风险预测：按节拍漂移、不良率变化、停机频次、点检异常四个因子给每台设备打分（0~100），返回风险排名、每个因子的原始值与贡献分、处置建议。用于班前会判断今天该先看哪台设备。仅系统管理员、设备工程师、班组长可用。",
                props(p("deviceCode", "string", "只看某台设备，例如 SMT-03，可省略"),
                        p("topN", "integer", "返回前几台，默认 5"),
                        p("windowDays", "integer", "统计窗口天数，默认 14")), list()));

        // ------------------------------------------------- L2 写操作（需确认） --
        tools.add(fn("ack_alarm", "【写操作·需二次确认】确认并关闭一条告警，记录处理人与备注。只有管理员、班组长、设备工程师、QC 可用。",
                props(p("alarmId", "integer", "告警编号，来自 query_alarms 返回的 id"),
                        p("remark", "string", "处理说明，可省略")), list("alarmId")));
        tools.add(fn("create_check_task", "【写操作·需二次确认】为指定设备生成今天的点检任务（幂等，已存在则跳过）。只有管理员、设备工程师、班组长可用。",
                props(p("deviceCode", "string", "设备编号，例如 SMT-03")), list("deviceCode")));
        tools.add(fn("report_device_fault", "【写操作·需二次确认】设备报修：开故障单、设备转为故障状态并给设备工程师推送告警。管理员、设备工程师、操作员、班组长可用。",
                props(p("deviceCode", "string", "设备编号，例如 SMT-03"),
                        p("faultDesc", "string", "故障现象，例如 吸嘴真空值偏低、抛料严重"),
                        p("faultLevel", "string", "故障等级：HIGH/MIDDLE/LOW，默认 MIDDLE")),
                list("deviceCode", "faultDesc")));
        tools.add(fn("dispose_defect", "【写操作·需二次确认】不良处置：返修 / 报废 / 让步接收，会联动在制品状态与工单报废数。只有管理员、QC、班组长可用。",
                props(p("defectNo", "string", "不良单号，例如 DF20261130001"),
                        p("handleType", "string", "REPAIR 返修 / SCRAP 报废 / CONCESSION 让步接收"),
                        p("remark", "string", "处置说明，可省略")), list("defectNo", "handleType")));

        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> tool : tools) {
            Map<String, Object> fn = (Map<String, Object>) tool.get("function");
            if (registry.allow(String.valueOf(fn.get("name")), role)) {
                filtered.add(tool);
            }
        }
        return filtered;
    }

    /** 工具中文名，前端展示"AI 查了哪些数据" */
    public String label(String name) {
        return switch (name == null ? "" : name) {
            case "get_dashboard" -> "今日生产总览";
            case "query_work_orders" -> "工单列表";
            case "get_work_order" -> "工单详情";
            case "trace_product" -> "产品全链路追溯";
            case "query_wip" -> "在制品列表";
            case "query_yield_by_process" -> "工序良率";
            case "query_defects" -> "不良记录与柏拉图";
            case "query_alarms" -> "告警清单";
            case "query_devices" -> "设备与点检保养";
            case "query_spc" -> "SPC 管制图";
            case "query_material_shortage" -> "物料缺料预警";
            case "query_fives" -> "5S 整改进展";
            case "search_knowledge" -> "系统知识库";
            case "query_device_health" -> "设备健康风险";
            case "ack_alarm" -> "确认告警";
            case "create_check_task" -> "生成点检任务";
            case "report_device_fault" -> "设备报修";
            case "dispose_defect" -> "不良处置";
            default -> name;
        };
    }

    /** 执行工具，返回结构化结果 */
    public Object execute(String name, Map<String, Object> args) {
        Map<String, Object> a = args == null ? new LinkedHashMap<>() : args;
        return switch (name == null ? "" : name) {
            case "get_dashboard" -> dashboard();
            case "query_work_orders" -> workOrders(str(a, "status"), num(a, "limit", 10));
            case "get_work_order" -> workOrder(str(a, "woNo"));
            case "trace_product" -> trace(str(a, "sn"));
            case "query_wip" -> wipList(str(a, "status"), num(a, "limit", 10));
            case "query_yield_by_process" -> reportService.yieldByProcess(str(a, "woNo"), num(a, "days", 7));
            case "query_defects" -> defects(num(a, "days", 7), str(a, "status"), num(a, "limit", 10));
            case "query_alarms" -> alarms(str(a, "status"), num(a, "limit", 10));
            case "query_devices" -> devices();
            case "query_spc" -> spc(str(a, "paramCode"));
            case "query_material_shortage" -> materialService.shortageList().stream().map(m -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("materialCode", m.getMaterialCode());
                item.put("materialName", m.getMaterialName());
                item.put("stockQty", m.getStockQty());
                item.put("safetyStock", m.getSafetyStock());
                return item;
            }).toList();
            case "query_fives" -> fives(str(a, "status"));
            case "query_device_health" -> deviceHealthService.healthRisk(
                    str(a, "deviceCode"), num(a, "topN", 5), num(a, "windowDays", 14));
            case "search_knowledge" -> knowledgeBase.search(str(a, "query"), 3).stream().map(e -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("title", e.getTitle());
                item.put("category", e.getCategory());
                item.put("content", e.getContent());
                return item;
            }).toList();
            case "ack_alarm" -> ackAlarm(a.get("alarmId"), str(a, "remark"));
            case "create_check_task" -> createCheckTask(str(a, "deviceCode"));
            case "report_device_fault" -> reportFault(str(a, "deviceCode"), str(a, "faultDesc"),
                    str(a, "faultLevel"));
            case "dispose_defect" -> disposeDefect(str(a, "defectNo"), str(a, "handleType"),
                    str(a, "remark"));
            default -> Map.of("error", "未知工具: " + name);
        };
    }

    // ------------------------------------------------------- 写操作（需确认） --

    private Map<String, Object> ackAlarm(Object alarmIdRaw, String remark) {
        long id = parseLong(alarmIdRaw, -1);
        if (id <= 0) {
            return Map.of("error", "请提供告警编号（数字），例如：确认告警 12");
        }
        SysAlarm alarm = alarmService.byId(id);
        if (alarm == null) {
            return Map.of("error", "告警不存在：" + id);
        }
        if (MesConst.Alarm.HANDLED.equals(alarm.getStatus())) {
            return Map.of("error", "该告警已处理，无需重复确认");
        }
        String note = remark == null || remark.isBlank()
                ? "AI 助手确认（" + UserContext.operator() + "）" : remark;
        alarmService.handle(id, note);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("alarmId", id);
        r.put("title", alarm.getTitle());
        r.put("status", MesConst.Alarm.HANDLED);
        r.put("handleBy", UserContext.operator());
        r.put("message", "告警 #" + id + "（" + alarm.getTitle() + "）已确认并关闭");
        return r;
    }

    private Map<String, Object> createCheckTask(String deviceCode) {
        if (deviceCode == null || deviceCode.isBlank()) {
            return Map.of("error", "请提供设备编号，例如 SMT-03");
        }
        String code = deviceCode.trim().toUpperCase();
        int created;
        try {
            created = deviceService.generateCheckPlanFor(code, LocalDate.now());
        } catch (Exception e) {
            return Map.of("error", String.valueOf(e.getMessage()));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("deviceCode", code);
        r.put("date", LocalDate.now().toString());
        r.put("created", created);
        r.put("message", created > 0
                ? "已为设备 " + code + " 生成今天的点检任务，请在【设备管理 → 设备点检】填写结果"
                : "设备 " + code + " 今天已有点检任务，未重复生成");
        return r;
    }

    private Map<String, Object> reportFault(String deviceCode, String faultDesc, String level) {
        if (deviceCode == null || deviceCode.isBlank()) {
            return Map.of("error", "请提供出故障的设备编号，例如 SMT-03");
        }
        if (faultDesc == null || faultDesc.isBlank()) {
            return Map.of("error", "请描述故障现象，例如：吸嘴真空值偏低、连续抛料");
        }
        DeviceFault fault = new DeviceFault();
        fault.setDeviceCode(deviceCode.trim().toUpperCase());
        fault.setFaultDesc(faultDesc.trim());
        fault.setFaultType("AI_REPORT");
        fault.setFaultLevel(normalizeLevel(level));
        DeviceFault saved;
        try {
            saved = deviceService.reportFault(fault);
        } catch (Exception e) {
            return Map.of("error", String.valueOf(e.getMessage()));
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("faultNo", saved.getFaultNo());
        r.put("deviceCode", saved.getDeviceCode());
        r.put("deviceName", saved.getDeviceName());
        r.put("faultLevel", saved.getFaultLevel());
        r.put("status", saved.getStatus());
        r.put("message", "已开故障单 " + saved.getFaultNo() + "，设备 " + saved.getDeviceName()
                + " 已转为故障状态并通知设备工程师");
        return r;
    }

    private Map<String, Object> disposeDefect(String defectNo, String handleType, String remark) {
        String type = normalizeDisposeType(handleType);
        if (type == null) {
            return Map.of("error", "处置方式只能是：返修 / 报废 / 让步接收");
        }
        QcDefect defect = qcService.findByNo(defectNo);
        if (defect == null) {
            return Map.of("error", "不良单不存在：" + defectNo);
        }
        if (MesConst.Defect.CLOSED.equals(defect.getHandleStatus())) {
            return Map.of("error", "该不良单已闭环，不能重复处置");
        }
        QcDefect saved = qcService.handleDefect(defect.getId(), type,
                remark == null || remark.isBlank() ? "AI 助手处置（" + UserContext.operator() + "）" : remark);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", true);
        r.put("defectNo", saved.getDefectNo());
        r.put("sn", saved.getSn());
        r.put("handleType", type);
        r.put("handleTypeText", AiCapabilityRegistry.defectTypeText(type));
        r.put("status", saved.getHandleStatus());
        r.put("message", "不良单 " + saved.getDefectNo() + " 已判定为"
                + AiCapabilityRegistry.defectTypeText(type) + "，在制品状态已联动更新");
        return r;
    }

    /**
     * 离线模式的写操作意图识别：只识别"动作"，不执行。
     * 命中后由对话服务签发确认令牌，等用户点确认再执行。
     */
    public Map<String, Object> writeIntent(String question) {
        String q = question == null ? "" : question;
        String upper = q.toUpperCase();
        Matcher defectNo = Pattern.compile("(DF\\d{8,})").matcher(upper);
        if (defectNo.find() && contains(q, "返修", "报废", "让步", "处置")) {
            String type = contains(q, "报废") ? MesConst.Defect.TYPE_SCRAP
                    : contains(q, "让步") ? MesConst.Defect.TYPE_CONCESSION : MesConst.Defect.TYPE_REPAIR;
            return action("dispose_defect", Map.of("defectNo", defectNo.group(1), "handleType", type));
        }
        if (contains(q, "报修")) {
            String code = firstDeviceCode(upper);
            Map<String, Object> args = new LinkedHashMap<>();
            if (code != null) {
                args.put("deviceCode", code);
            }
            String desc = afterKeyword(q, "报修");
            if (desc != null && !desc.isBlank()) {
                args.put("faultDesc", desc);
            }
            if (contains(q, "严重", "停机", "HIGH")) {
                args.put("faultLevel", "HIGH");
            }
            return action("report_device_fault", args);
        }
        if (contains(q, "点检") && contains(q, "生成", "安排", "创建", "建一个")) {
            String code = firstDeviceCode(upper);
            return code == null ? null : action("create_check_task", Map.of("deviceCode", code));
        }
        if (contains(q, "告警", "报警") && contains(q, "确认", "处理", "关闭")
                || contains(q, "确认告警")) {
            Matcher m = Pattern.compile("(?:告警|报警)[^0-9]{0,6}(\\d{1,7})").matcher(q);
            if (m.find()) {
                return action("ack_alarm", Map.of("alarmId", m.group(1)));
            }
            Matcher hash = Pattern.compile("#\\s*(\\d{1,7})").matcher(q);
            if (hash.find()) {
                return action("ack_alarm", Map.of("alarmId", hash.group(1)));
            }
        }
        return null;
    }

    private Map<String, Object> action(String capability, Map<String, Object> args) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("capability", capability);
        m.put("args", args);
        return m;
    }

    private String firstDeviceCode(String upper) {
        Matcher m = Pattern.compile("\\b([A-Z]{2,4}(?:-[A-Z0-9]{1,4}){1,3})\\b").matcher(upper);
        while (m.find()) {
            String code = m.group(1);
            if (deviceService.byCode(code) != null) {
                return code;
            }
        }
        return null;
    }

    private String afterKeyword(String text, String keyword) {
        int i = text.indexOf(keyword);
        if (i < 0) {
            return null;
        }
        String rest = text.substring(i + keyword.length());
        rest = rest.replaceAll("^[\\s:：,，、]+", "").trim();
        return rest.length() > 60 ? rest.substring(0, 60) : rest;
    }

    private String normalizeLevel(String level) {
        if (level == null) {
            return "MIDDLE";
        }
        return switch (level.trim().toUpperCase()) {
            case "HIGH", "严重", "高" -> "HIGH";
            case "LOW", "低" -> "LOW";
            default -> "MIDDLE";
        };
    }

    private String normalizeDisposeType(String type) {
        if (type == null) {
            return null;
        }
        String t = type.trim().toUpperCase();
        if (t.contains("返修") || t.contains("REPAIR")) {
            return MesConst.Defect.TYPE_REPAIR;
        }
        if (t.contains("报废") || t.contains("SCRAP")) {
            return MesConst.Defect.TYPE_SCRAP;
        }
        if (t.contains("让步") || t.contains("CONCESSION")) {
            return MesConst.Defect.TYPE_CONCESSION;
        }
        return null;
    }

    private long parseLong(Object v, long def) {
        if (v == null) {
            return def;
        }
        try {
            return Math.round(Double.parseDouble(String.valueOf(v)));
        } catch (Exception e) {
            return def;
        }
    }

    /** 供离线模式使用：按用户提问猜测要查哪些工具并直接执行 */
    public List<String> guessTools(String question) {
        List<String> list = new ArrayList<>();
        String q = question == null ? "" : question;
        if (contains(q, "产量", "良率", "看板", "在制", "today", "今天", "总览", "概览", "KPI")) {
            list.add("get_dashboard");
        }
        if (contains(q, "追溯", "履历", "二维码", "批次")) {
            if (q.matches(".*[A-Z]{2,4}\\d{8,}-\\d{5}.*")) {
                list.add("trace_product");
            }
        }
        if (contains(q, "工单")) {
            list.add("query_work_orders");
        }
        if (q.matches(".*WO\\d{11}.*") && contains(q, "工单", "齐套", "详情", "进度", "这个订单", "该订单")) {
            list.add("get_work_order");
        }
        if (contains(q, "不良", "缺陷", "柏拉图", "报废")) {
            list.add("query_defects");
        }
        if (contains(q, "告警", "报警", "异常")) {
            list.add("query_alarms");
        }
        if (contains(q, "设备", "点检", "保养", "故障", "OEE")) {
            list.add("query_devices");
        }
        if (contains(q, "健康", "最可能出问题", "先看哪台", "重点关注哪台", "风险", "预防性维护")) {
            list.add("query_device_health");
        }
        if (contains(q, "SPC", "管制", "cpk", "过程能力", "判异")) {
            list.add("query_spc");
        }
        if (contains(q, "缺料", "库存", "物料短缺", "安全库存")
                || (contains(q, "物料") && contains(q, "不足", "缺", "预警", "低于", "少"))) {
            list.add("query_material_shortage");
        }
        if (contains(q, "5S")) {
            list.add("query_fives");
        }
        if (contains(q, "工序", "瓶颈")) {
            list.add("query_yield_by_process");
        }
        return list;
    }

    // ------------------------------------------------------------- 具体实现 --

    private Map<String, Object> dashboard() {
        Map<String, Object> d = reportService.dashboard();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kpi", d.get("kpi"));
        result.put("workOrderBoard", d.get("board"));
        result.put("deviceStatus", d.get("deviceStatus"));
        result.put("dataDate", d.get("dataDate"));
        result.put("dataIsToday", d.get("dataIsToday"));
        result.put("oeeTrend", d.get("oeeTrend"));
        return result;
    }

    private List<Map<String, Object>> workOrders(String status, int limit) {
        List<ProdWorkOrder> list = workOrderService.page(1, Math.max(1, Math.min(limit, 50)), status, null)
                .getRecords();
        List<Map<String, Object>> result = new ArrayList<>();
        for (ProdWorkOrder wo : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("woNo", wo.getWoNo());
            item.put("product", wo.getProductCode() + " " + wo.getProductName());
            item.put("status", wo.getStatus());
            item.put("planQty", wo.getPlanQty());
            item.put("doneQty", wo.getDoneQty());
            item.put("goodQty", wo.getGoodQty());
            item.put("defectQty", wo.getDefectQty());
            item.put("progress", wo.getProgress());
            item.put("defectRate", wo.getDefectRate());
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> workOrder(String woNo) {
        if (woNo == null || woNo.isBlank()) {
            return Map.of("error", "请提供工单号，例如 WO20260925002");
        }
        ProdWorkOrder wo = workOrderService.getByNo(woNo);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("woNo", wo.getWoNo());
        item.put("product", wo.getProductCode() + " " + wo.getProductName());
        item.put("status", wo.getStatus());
        item.put("planQty", wo.getPlanQty());
        item.put("doneQty", wo.getDoneQty());
        item.put("goodQty", wo.getGoodQty());
        item.put("defectQty", wo.getDefectQty());
        item.put("scrapQty", wo.getScrapQty());
        item.put("programVersion", wo.getProgramVersion());
        item.put("kitCheckResult", wo.getKitCheckResult());
        item.put("actualStartTime", wo.getActualStartTime());
        item.put("planEndTime", wo.getPlanEndTime());
        item.put("customer", wo.getCustomer());
        return item;
    }

    private Map<String, Object> trace(String sn) {
        if (sn == null || sn.isBlank()) {
            return Map.of("error", "请提供产品二维码，例如 WO20260925002-00077");
        }
        Map<String, Object> t = traceService.trace(sn.trim());
        ProdWip wip = (ProdWip) t.get("wip");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sn", t.get("sn"));
        result.put("conclusion", t.get("conclusion"));
        result.put("status", wip.getStatus());
        result.put("progress", t.get("progress"));
        result.put("workOrder", t.get("workOrder") == null ? null
                : ((ProdWorkOrder) t.get("workOrder")).getWoNo());
        @SuppressWarnings("unchecked")
        List<ProdWipLog> logs = (List<ProdWipLog>) t.get("processLogs");
        result.put("processLogs", logs.stream().map(l -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("seq", l.getSeqNo() == null ? null : l.getSeqNo() + 1);
            item.put("process", l.getProcessName());
            item.put("operator", l.getOperator());
            item.put("device", l.getDeviceCode());
            item.put("result", l.getResult());
            item.put("outTime", l.getOutTime());
            return item;
        }).toList());
        @SuppressWarnings("unchecked")
        List<QcDefect> defects = (List<QcDefect>) t.get("defects");
        result.put("defects", defects.stream().map(d -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("defectNo", d.getDefectNo());
            item.put("defectName", d.getDefectName());
            item.put("process", d.getProcessCode());
            item.put("handleType", d.getHandleType());
            item.put("status", d.getHandleStatus());
            return item;
        }).toList());
        @SuppressWarnings("unchecked")
        List<QcInspect> inspects = (List<QcInspect>) t.get("inspections");
        result.put("inspections", inspects.stream().map(i -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", i.getInspectType());
            item.put("result", i.getResult());
            item.put("time", i.getInspectTime());
            return item;
        }).toList());
        @SuppressWarnings("unchecked")
        List<com.qtech.mes.entity.ProdMaterialRecord> materials =
                (List<com.qtech.mes.entity.ProdMaterialRecord>) t.get("materials");
        result.put("materials", materials.stream().map(m -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("materialCode", m.getMaterialCode());
            item.put("materialName", m.getMaterialName());
            item.put("batch", m.getMaterialBatch());
            return item;
        }).toList());
        return result;
    }

    private List<Map<String, Object>> wipList(String status, int limit) {
        List<ProdWip> list = wipService.page(1, Math.max(1, Math.min(limit, 50)), status, null).getRecords();
        List<Map<String, Object>> result = new ArrayList<>();
        for (ProdWip w : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sn", w.getSn());
            item.put("workOrder", w.getWoNo());
            item.put("currentProcess", w.getCurrentProcessName());
            item.put("status", w.getStatus());
            item.put("progress", (w.getFinishStep() == null ? 0 : w.getFinishStep()) + "/" + w.getTotalStep());
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> defects(int days, String status, int limit) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> pareto = qcService.pareto(days, null);
        result.put("totalDefectQty", pareto.get("total"));
        result.put("topDefects", pareto.get("items"));
        result.put("byProcess", qcService.defectByProcess(days));
        result.put("windowDays", days);
        result.put("from", pareto.get("from"));
        result.put("asOf", pareto.get("asOf"));
        List<QcDefect> list = qcService.defectPage(1, Math.max(1, Math.min(limit, 50)), status, null).getRecords();
        result.put("recent", list.stream().map(d -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("defectNo", d.getDefectNo());
            item.put("sn", d.getSn());
            item.put("defectName", d.getDefectName());
            item.put("process", d.getProcessCode());
            item.put("status", d.getHandleStatus());
            item.put("handleType", d.getHandleType());
            item.put("discoverTime", d.getDiscoverTime());
            return item;
        }).toList());
        return result;
    }

    private List<Map<String, Object>> alarms(String status, int limit) {
        List<SysAlarm> list = alarmService.page(1, Math.max(1, Math.min(limit, 50)), status, null).getRecords();
        List<Map<String, Object>> result = new ArrayList<>();
        for (SysAlarm a : list) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("level", a.getAlarmLevel());
            item.put("type", a.getAlarmType());
            item.put("title", a.getTitle());
            item.put("content", a.getContent());
            item.put("status", a.getStatus());
            item.put("time", a.getCreateTime());
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> devices() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", deviceService.deviceStatusSummary());
        List<DeviceCheck> checks = deviceService.checkPage(1, 20, "TODO", null).getRecords();
        result.put("pendingCheck", checks.stream().map(c -> c.getDeviceName()).toList());
        List<DeviceMaintain> maintains = deviceService.maintainPage(1, 20, "TODO").getRecords();
        result.put("pendingMaintain", maintains.stream().map(m -> m.getDeviceName()).toList());
        List<DeviceFault> faults = deviceService.faultPage(1, 20, "OPEN").getRecords();
        result.put("openFaults", faults.stream().map(f -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("faultNo", f.getFaultNo());
            item.put("device", f.getDeviceName());
            item.put("faultDesc", f.getFaultDesc());
            item.put("level", f.getFaultLevel());
            item.put("faultTime", f.getFaultTime());
            return item;
        }).toList());
        result.put("oeeTrend", deviceService.oeeTrend(7));
        return result;
    }

    private Object spc(String paramCode) {
        if (paramCode != null && !paramCode.isBlank()) {
            return qcService.controlChart(paramCode.trim(), 30);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (String code : List.of("WB_PULL", "WB_TEMP", "PLASMA_ANGLE", "AA_CPS", "MOUNT_VAC")) {
            try {
                Map<String, Object> c = qcService.controlChart(code, 30);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("paramCode", c.get("paramCode"));
                item.put("paramName", c.get("paramName"));
                item.put("cl", c.get("cl"));
                item.put("ucl", c.get("ucl"));
                item.put("lcl", c.get("lcl"));
                item.put("cpk", c.get("cpk"));
                item.put("violationCount", c.get("violationCount"));
                item.put("specViolationCount", c.get("specViolationCount"));
                item.put("capability", c.get("capability"));
                item.put("from", c.get("from"));
                item.put("asOf", c.get("asOf"));
                list.add(item);
            } catch (Exception ignored) {
                // 该参数暂无数据
            }
        }
        return list;
    }

    private Map<String, Object> fives(String status) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("stats", fivesService.stats(30));
        List<FivesIssue> list = fivesService.page(1, 10, status, null, null).getRecords();
        result.put("recent", list.stream().map(i -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("issueNo", i.getIssueNo());
            item.put("area", i.getArea());
            item.put("type", i.getIssueType());
            item.put("description", i.getDescription());
            item.put("owner", i.getOwner());
            item.put("status", i.getStatus());
            item.put("dueDate", i.getDueDate());
            item.put("overdue", i.getOverdueFlag() != null && i.getOverdueFlag() == 1);
            return item;
        }).toList());
        return result;
    }

    /** 供离线模式渲染用：把工单状态转成中文 */
    public String statusText(String status) {
        if (status == null) {
            return "-";
        }
        return switch (status) {
            case MesConst.Wo.CREATED -> "已创建";
            case MesConst.Wo.KIT_OK -> "齐套通过";
            case MesConst.Wo.LINE_OK -> "待开工";
            case MesConst.Wo.RUNNING -> "生产中";
            case MesConst.Wo.PAUSED -> "已暂停";
            // MesConst.Wo.CLOSED 与 MesConst.Defect.CLOSED 取值相同（都是 CLOSED），
            // switch 不允许重复 case，这里合并为一种表述
            case "CLOSED" -> "已完成/已闭环";
            case MesConst.Wip.WAITING -> "在制";
            case MesConst.Wip.DEFECT -> "不良待处理";
            case MesConst.Wip.REPAIR -> "返修中";
            case MesConst.Wip.FINISHED -> "已完工";
            case MesConst.Wip.SCRAP -> "已报废";
            case MesConst.Defect.OPEN -> "待处理";
            default -> status;
        };
    }

    // ------------------------------------------------------------- 小工具 --

    private boolean contains(String text, String... words) {
        String lower = text.toLowerCase();
        for (String w : words) {
            if (lower.contains(w.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    private String str(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? null : String.valueOf(v);
    }

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) {
            return def;
        }
        try {
            return (int) Double.parseDouble(String.valueOf(v));
        } catch (Exception e) {
            return def;
        }
    }

    private Map<String, Object> fn(String name, String desc, Map<String, Object> properties,
                                   List<String> required) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("type", "object");
        params.put("properties", properties);
        if (!required.isEmpty()) {
            params.put("required", required);
        }
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", desc);
        function.put("parameters", params);
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "function");
        tool.put("function", function);
        return tool;
    }

    /** 由 p(...) 生成的字段描述组装成 JSON Schema 的 properties */
    private Map<String, Object> props(Object... fields) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (Object field : fields) {
            if (field instanceof Object[] arr && arr.length >= 3) {
                Map<String, Object> def = new LinkedHashMap<>();
                def.put("type", String.valueOf(arr[1]));
                def.put("description", String.valueOf(arr[2]));
                map.put(String.valueOf(arr[0]), def);
            }
        }
        return map;
    }

    private Object p(String name, String type, String desc) {
        return new Object[]{name, type, desc};
    }

    private List<String> list(String... names) {
        return new ArrayList<>(List.of(names));
    }
}
