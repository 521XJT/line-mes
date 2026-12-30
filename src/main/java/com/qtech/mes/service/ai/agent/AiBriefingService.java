package com.qtech.mes.service.ai.agent;

import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.service.AlarmService;
import com.qtech.mes.service.DeviceService;
import com.qtech.mes.service.FivesService;
import com.qtech.mes.service.MaterialService;
import com.qtech.mes.service.QcService;
import com.qtech.mes.service.ReportService;
import com.qtech.mes.service.WorkOrderService;
import com.qtech.mes.service.ai.health.DeviceHealthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 今日简报：规则引擎找事实，大模型只说人话。
 *
 * 每条洞察都由一条确定性规则算出来，必带"依据"（原始数字）与"可执行动作"。
 * 这样班前会看到的不是"AI 猜的"，而是可回到原始记录核对的事实。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiBriefingService {

    private final ReportService reportService;
    private final AlarmService alarmService;
    private final DeviceService deviceService;
    private final QcService qcService;
    private final MaterialService materialService;
    private final FivesService fivesService;
    private final WorkOrderService workOrderService;
    private final DeviceHealthService deviceHealthService;
    private final AiCapabilityRegistry registry;

    private static final List<String> SPC_PARAMS =
            List.of("WB_PULL", "WB_TEMP", "PLASMA_ANGLE", "AA_CPS", "MOUNT_VAC");

    public Map<String, Object> briefing(String role) {
        List<Map<String, Object>> items = new ArrayList<>();
        Map<String, Object> kpi = kpi();
        addHealth(items, role);
        addAlarms(items, role, kpi);
        addYield(items, role, kpi);
        addKit(items, role);
        addFaults(items, role);
        addChecks(items, role);
        addFives(items, role, kpi);
        addOutputGap(items, role, kpi);
        addSpc(items, role);

        items.sort(Comparator.comparingInt((Map<String, Object> m) -> rank(String.valueOf(m.get("severity")))));
        Map<String, Object> result = new LinkedHashMap<>();
        long danger = items.stream().filter(i -> "danger".equals(i.get("severity"))).count();
        long warn = items.stream().filter(i -> "warn".equals(i.get("severity"))).count();
        result.put("items", items);
        result.put("danger", danger);
        result.put("warn", warn);
        result.put("pending", danger + warn);
        result.put("generatedAt", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
        result.put("summary", items.isEmpty() ? "当前没有需要立即处理的异常，产线运行平稳。"
                : "共 " + items.size() + " 条洞察，其中高风险 " + danger + " 条、需关注 " + warn + " 条。");
        return result;
    }

    /** 供提示词引用：把前几条事实写成一行行文本 */
    public String promptSummary(String role) {
        try {
            Map<String, Object> b = briefing(role);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) b.get("items");
            if (items.isEmpty()) {
                return "今日无高风险洞察";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(4, items.size()); i++) {
                Map<String, Object> it = items.get(i);
                sb.append("- [").append(severityText(String.valueOf(it.get("severity")))).append("] ")
                        .append(it.get("title")).append("：").append(it.get("detail")).append("\n");
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("生成简报摘要失败: {}", e.getMessage());
            return null;
        }
    }

    // -------------------------------------------------------------- 规则 --

    @SuppressWarnings("unchecked")
    private void addHealth(List<Map<String, Object>> items, String role) {
        try {
            Map<String, Object> hr = deviceHealthService.healthRisk(null, 3, 14);
            List<Map<String, Object>> list = (List<Map<String, Object>>) hr.get("items");
            if (list == null || list.isEmpty()) {
                return;
            }
            Map<String, Object> top = list.get(0);
            int score = toInt(top.get("riskScore"));
            if (score < 40) {
                return;
            }
            String advice = String.valueOf(top.get("advice"));
            Map<String, Object> action = action("create_check_task", role,
                    Map.of("deviceCode", String.valueOf(top.get("deviceCode"))), "生成点检任务");
            items.add(item("health", score >= 70 ? "danger" : "warn",
                    "设备健康风险：" + top.get("deviceName") + " " + score + " 分 / " + top.get("level"),
                    "窗口 " + hr.get("window") + "，四因子加权；建议：" + advice,
                    "风险分 " + score, action, "device"));
        } catch (Exception e) {
            log.debug("简报-健康规则失败: {}", e.getMessage());
        }
    }

    private void addAlarms(List<Map<String, Object>> items, String role, Map<String, Object> kpi) {
        long unread = toLong(kpi.get("unreadAlarms"));
        if (unread < 3) {
            return;
        }
        String title = unread >= 8 ? "告警积压 " + unread + " 条待处理" : "有 " + unread + " 条未处理告警";
        items.add(item("alarm", unread >= 8 ? "danger" : "warn", title,
                "未处理告警会掩盖真正的异常；建议按等级从高到低逐条确认。",
                "未处理 " + unread + " 条", action("query_alarms", role, Map.of("status", "UNREAD"), "查看告警"), "alarm"));
    }

    private void addYield(List<Map<String, Object>> items, String role, Map<String, Object> kpi) {
        long good = toLong(kpi.get("todayOutput"));
        long defect = toLong(kpi.get("todayDefect"));
        long total = good + defect;
        if (total < 50) {
            return;
        }
        double yield = good * 100.0 / total;
        if (yield >= 95) {
            return;
        }
        items.add(item("yield", yield < 92 ? "danger" : "warn",
                "今日良率 " + round1(yield) + "%，低于 95%",
                "今日完工 " + good + " 台、不良 " + defect + " 台；建议用柏拉图定位 TOP 不良现象。",
                "良率 " + round1(yield) + "%",
                action("query_defects", role, Map.of("days", 1), "分析不良"), "qc"));
    }

    private void addKit(List<Map<String, Object>> items, String role) {
        try {
            List<ProdWorkOrder> orders = workOrderService.page(1, 10, null, null).getRecords();
            for (ProdWorkOrder wo : orders) {
                if (wo.getKitCheckResult() != null && "FAIL".equalsIgnoreCase(wo.getKitCheckResult())) {
                    items.add(item("kit", "danger", "工单 " + wo.getWoNo() + " 齐套校验未通过",
                            "缺料会导致开工即停线；建议先补料再开工。",
                            "齐套 FAIL", action("query_material_shortage", role, Map.of(), "查看缺料"), "material"));
                    return;
                }
            }
            List<BaseMaterial> shortage = materialService.shortageList();
            if (!shortage.isEmpty()) {
                items.add(item("kit", "warn", shortage.size() + " 种物料低于安全库存",
                        "最低：" + shortage.get(0).getMaterialName() + " 库存 "
                                + shortage.get(0).getStockQty() + "，安全库存 " + shortage.get(0).getSafetyStock(),
                        "缺料 " + shortage.size() + " 种",
                        action("query_material_shortage", role, Map.of(), "查看缺料"), "material"));
            }
        } catch (Exception e) {
            log.debug("简报-齐套规则失败: {}", e.getMessage());
        }
    }

    private void addFaults(List<Map<String, Object>> items, String role) {
        try {
            List<DeviceFault> faults = deviceService.faultPage(1, 5, "OPEN").getRecords();
            if (faults.isEmpty()) {
                return;
            }
            boolean high = faults.stream().anyMatch(f -> "HIGH".equalsIgnoreCase(f.getFaultLevel()));
            DeviceFault first = faults.get(0);
            items.add(item("fault", high ? "danger" : "warn",
                    "未闭环设备故障 " + faults.size() + " 单",
                    first.getDeviceName() + "：" + first.getFaultDesc() + "（" + first.getFaultTime() + "）",
                    "OPEN " + faults.size() + " 单", null, "device"));
        } catch (Exception e) {
            log.debug("简报-故障规则失败: {}", e.getMessage());
        }
    }

    private void addChecks(List<Map<String, Object>> items, String role) {
        try {
            LocalDateTime now = LocalDateTime.now();
            if (now.getHour() < 9) {
                return;
            }
            List<DeviceCheck> todo = deviceService.checkPage(1, 5, "TODO", LocalDate.now()).getRecords();
            if (todo.isEmpty()) {
                return;
            }
            int overdue = (int) deviceService.checkPage(1, 1, "TODO",
                    LocalDate.now().minusDays(1)).getTotal();
            String title = overdue > 0 ? "点检任务逾期 " + overdue + " 项"
                    : "今日还有 " + todo.size() + " 台设备未点检";
            items.add(item("check", overdue > 0 ? "danger" : "warn", title,
                    "未点检设备：" + todo.stream().map(DeviceCheck::getDeviceName).limit(3)
                            .reduce((a, b) -> a + "、" + b).orElse("-"),
                    "TODO " + todo.size(), null, "device"));
        } catch (Exception e) {
            log.debug("简报-点检规则失败: {}", e.getMessage());
        }
    }

    private void addFives(List<Map<String, Object>> items, String role, Map<String, Object> kpi) {
        long overdue = toLong(kpi.get("fivesOverdue"));
        if (overdue <= 0) {
            return;
        }
        items.add(item("fives", "warn", "5S 整改逾期 " + overdue + " 条",
                "逾期问题会在审核时被扣分，建议班后集中清理。",
                "逾期 " + overdue + " 条", action("query_fives", role, Map.of(), "查看 5S"), "fives"));
    }

    private void addOutputGap(List<Map<String, Object>> items, String role, Map<String, Object> kpi) {
        long plan = toLong(kpi.get("planToday"));
        long output = toLong(kpi.get("todayOutput"));
        if (plan <= 0 || LocalDateTime.now().getHour() < 15) {
            return;
        }
        double rate = output * 100.0 / plan;
        if (rate >= 70) {
            return;
        }
        items.add(item("output", "warn", "今日计划达成 " + round1(rate) + "%",
                "计划 " + plan + " 台，已完工 " + output + " 台；按当前节拍需要评估是否加班或调整排产。",
                "达成 " + round1(rate) + "%", action("get_dashboard", role, Map.of(), "查看看板"), "dashboard"));
    }

    private void addSpc(List<Map<String, Object>> items, String role) {
        for (String code : SPC_PARAMS) {
            try {
                Map<String, Object> c = qcService.controlChart(code, 25);
                int violations = toInt(c.get("violationCount"));
                if (violations <= 0) {
                    continue;
                }
                items.add(item("spc", violations >= 3 ? "danger" : "warn",
                        "SPC 判异：" + c.get("paramName") + " 有 " + violations + " 个判异点",
                        "CL=" + c.get("cl") + "，UCL=" + c.get("ucl") + "，LCL=" + c.get("lcl")
                                + "，Cpk=" + c.get("cpk") + "；先查设备参数与来料批次。",
                        "判异 " + violations + " 点",
                        action("query_spc", role, Map.of("paramCode", code), "查看管制图"), "qc"));
                return;
            } catch (Exception e) {
                log.debug("简报-SPC 规则失败 {}: {}", code, e.getMessage());
            }
        }
    }

    // -------------------------------------------------------------- 组装 --

    @SuppressWarnings("unchecked")
    private Map<String, Object> kpi() {
        try {
            Map<String, Object> dash = reportService.dashboard();
            Object kpi = dash.get("kpi");
            return kpi instanceof Map ? (Map<String, Object>) kpi : Map.of();
        } catch (Exception e) {
            log.debug("简报-取 KPI 失败: {}", e.getMessage());
            return Map.of();
        }
    }

    private Map<String, Object> item(String code, String severity, String title, String detail,
                                     String metric, Map<String, Object> action, String route) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("code", code);
        item.put("severity", severity);
        item.put("severityText", severityText(severity));
        item.put("title", title);
        item.put("detail", detail);
        item.put("metric", metric);
        item.put("route", route);
        if (action != null) {
            item.put("action", action);
        }
        return item;
    }

    private Map<String, Object> action(String capability, String role, Map<String, Object> args, String label) {
        AiCapability cap = registry.of(capability);
        if (cap == null) {
            return null;
        }
        Map<String, Object> action = new LinkedHashMap<>();
        action.put("capability", capability);
        action.put("args", args);
        action.put("label", label);
        action.put("confirm", cap.isConfirm());
        action.put("allowed", registry.allow(capability, role));
        if (!registry.allow(capability, role)) {
            action.put("hint", "需要 " + String.join("/", cap.getRoles().stream()
                    .map(AiCapabilityRegistry::roleText).toList()) + " 角色");
        }
        return action;
    }

    private int rank(String severity) {
        return switch (severity) {
            case "danger" -> 0;
            case "warn" -> 1;
            default -> 2;
        };
    }

    public static String severityText(String severity) {
        return switch (severity == null ? "" : severity) {
            case "danger" -> "高风险";
            case "warn" -> "需关注";
            default -> "提示";
        };
    }

    private long toLong(Object v) {
        if (v == null) {
            return 0;
        }
        try {
            return Math.round(Double.parseDouble(String.valueOf(v)));
        } catch (Exception e) {
            return 0;
        }
    }

    private int toInt(Object v) {
        return (int) toLong(v);
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
