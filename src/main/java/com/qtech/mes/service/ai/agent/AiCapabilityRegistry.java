package com.qtech.mes.service.ai.agent;

import com.qtech.mes.common.MesConst;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 能力注册表：智能体能做什么、谁能做、要不要确认，全部由行业模板声明。
 *
 * 设计原则：
 * 1) 模型不决定权限。权限由服务端按登录用户角色推导，客户端传什么都不影响；
 * 2) 模型只看到本角色可见的能力，越权能力根本不出现在 tools 里；
 * 3) 写操作一律 L2，必须二次确认，确认后执行并写审计；
 * 4) 缺必填槽位时不猜，直接反问用户；
 * 5) 能力、角色矩阵、处置剧本放在 ai/capabilities-*.yml，新产线先换模板而不是改代码。
 */
@Component
public class AiCapabilityRegistry {

    public static final String DEFAULT_TEMPLATE = "classpath:ai/capabilities-cob-smt.yml";

    private static final List<String> ALL_ROLES = List.of(
            MesConst.Role.ADMIN, MesConst.Role.TEAM_LEADER, MesConst.Role.OPERATOR,
            MesConst.Role.QC, MesConst.Role.EQUIPMENT_ENGINEER);

    private final List<AiCapability> capabilities;
    private final Map<String, Object> meta;
    private final List<Map<String, Object>> runbooks;

    public AiCapabilityRegistry() {
        this(DEFAULT_TEMPLATE);
    }

    @SuppressWarnings("unchecked")
    public AiCapabilityRegistry(String location) {
        Map<String, Object> root;
        try (InputStream in = open(location)) {
            Object loaded = new Yaml().load(in);
            if (!(loaded instanceof Map<?, ?>)) {
                throw new IllegalStateException("能力模板格式错误：" + location);
            }
            root = (Map<String, Object>) loaded;
        } catch (IOException e) {
            throw new IllegalStateException("无法读取能力模板：" + location, e);
        }

        Object metaObj = root.get("meta");
        if (!(metaObj instanceof Map<?, ?>)) {
            throw new IllegalStateException("能力模板缺少 meta：" + location);
        }
        this.meta = Collections.unmodifiableMap(new LinkedHashMap<>((Map<String, Object>) metaObj));

        Object capsObj = root.get("capabilities");
        if (!(capsObj instanceof List<?> capList) || capList.isEmpty()) {
            throw new IllegalStateException("能力模板缺少 capabilities：" + location);
        }
        List<AiCapability> list = new ArrayList<>();
        for (Object obj : capList) {
            if (!(obj instanceof Map<?, ?>)) {
                throw new IllegalStateException("能力项格式错误：" + location);
            }
            Map<String, Object> m = (Map<String, Object>) obj;
            String code = str(m, "code");
            String label = str(m, "label");
            String level = str(m, "level");
            String hint = str(m, "hint");
            if (code.isBlank() || label.isBlank()) {
                throw new IllegalStateException("能力项缺少 code/label：" + location);
            }
            if (!AiCapability.QUERY.equals(level) && !AiCapability.OPERATE.equals(level)
                    && !AiCapability.ADMIN.equals(level)) {
                throw new IllegalStateException("能力 " + code + " 的 level 非法：" + level);
            }
            List<String> roles = new ArrayList<>();
            if (m.get("roles") instanceof List<?> roleList) {
                for (Object r : roleList) {
                    String role = String.valueOf(r);
                    if (!ALL_ROLES.contains(role)) {
                        throw new IllegalStateException("能力 " + code + " 的角色非法：" + role);
                    }
                    roles.add(role);
                }
            }
            if (roles.isEmpty()) {
                throw new IllegalStateException("能力 " + code + " 未配置 roles");
            }
            List<String> slots = new ArrayList<>();
            if (m.get("slots") instanceof List<?> slotList) {
                for (Object s : slotList) {
                    slots.add(String.valueOf(s));
                }
            }
            boolean confirm = Boolean.TRUE.equals(m.get("confirm"));
            if (AiCapability.OPERATE.equals(level) && !confirm) {
                throw new IllegalStateException("L2 操作必须开启二次确认：" + code);
            }
            if (AiCapability.QUERY.equals(level) && confirm) {
                throw new IllegalStateException("L1 查询不应开启二次确认：" + code);
            }
            list.add(new AiCapability(code, label, level, List.copyOf(roles), confirm, List.copyOf(slots), hint));
        }
        this.capabilities = List.copyOf(list);

        List<Map<String, Object>> rbList = new ArrayList<>();
        if (root.get("runbooks") instanceof List<?> runbookList) {
            for (Object obj : runbookList) {
                if (obj instanceof Map<?, ?> m) {
                    rbList.add(Collections.unmodifiableMap(new LinkedHashMap<>((Map<String, Object>) m)));
                }
            }
        }
        this.runbooks = List.copyOf(rbList);
    }

    private static InputStream open(String location) {
        String loc = location == null ? "" : location.trim();
        try {
            if (loc.startsWith("classpath:")) {
                String path = loc.substring("classpath:".length());
                while (path.startsWith("/")) {
                    path = path.substring(1);
                }
                ClassPathResource res = new ClassPathResource(path);
                if (!res.exists()) {
                    throw new IllegalStateException("找不到能力模板：" + location);
                }
                return res.getInputStream();
            }
            return Files.newInputStream(Path.of(loc));
        } catch (IOException e) {
            throw new IllegalStateException("无法读取能力模板：" + location, e);
        }
    }

    /** 当前生效的行业模板：能力元数据、角色矩阵与异常处置剧本 */
    public Map<String, Object> template() {
        Map<String, Object> t = new LinkedHashMap<>(meta);
        t.put("capabilityCount", capabilities.size());
        t.put("runbooks", runbooks);
        return t;
    }

    public Map<String, Object> meta() {
        return meta;
    }

    public List<Map<String, Object>> runbooks() {
        return runbooks;
    }

    public List<AiCapability> all() {
        return capabilities;
    }

    public AiCapability of(String code) {
        for (AiCapability c : capabilities) {
            if (c.getCode().equals(code)) {
                return c;
            }
        }
        return null;
    }

    /** 当前角色可见的能力：管理员全量，其他角色按 roles 过滤 */
    public List<AiCapability> visible(String role) {
        if (MesConst.Role.ADMIN.equals(role)) {
            return capabilities;
        }
        List<AiCapability> list = new ArrayList<>();
        for (AiCapability c : capabilities) {
            if (c.getRoles().contains(role)) {
                list.add(c);
            }
        }
        return list;
    }

    public boolean allow(String code, String role) {
        AiCapability c = of(code);
        return c != null && (MesConst.Role.ADMIN.equals(role) || c.getRoles().contains(role));
    }

    /** 供提示词使用：把可见能力写成清单，模型据此决定调什么 */
    public String promptList(String role) {
        StringBuilder sb = new StringBuilder();
        for (AiCapability c : visible(role)) {
            sb.append("- ").append(c.getCode()).append("（").append(c.getLabel()).append("，")
                    .append(levelText(c.getLevel())).append("）：").append(c.getHint());
            if (c.isConfirm()) {
                sb.append("；执行前必须二次确认");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    public static String levelText(String level) {
        return switch (level == null ? "" : level) {
            case AiCapability.QUERY -> "L1 查询";
            case AiCapability.OPERATE -> "L2 操作";
            case AiCapability.ADMIN -> "L3 管理";
            default -> level;
        };
    }

    public static String roleText(String role) {
        return switch (role == null ? "" : role) {
            case MesConst.Role.ADMIN -> "系统管理员";
            case MesConst.Role.TEAM_LEADER -> "班组长";
            case MesConst.Role.OPERATOR -> "产线操作员";
            case MesConst.Role.QC -> "QC 质检";
            case MesConst.Role.EQUIPMENT_ENGINEER -> "设备工程师";
            default -> role;
        };
    }

    /** 把一次待确认动作翻译成人话，前端确认卡与审计都用它 */
    public static String actionSummary(String code, Map<String, Object> args) {
        Map<String, Object> a = args == null ? Map.of() : args;
        String device = str(a, "deviceCode", "该设备");
        return switch (code == null ? "" : code) {
            case "ack_alarm" -> "确认告警 #" + str(a, "alarmId", "?")
                    + (str(a, "remark", "").isBlank() ? "" : "，备注：" + str(a, "remark", ""));
            case "create_check_task" -> "为设备 " + device + " 生成今日点检任务";
            case "report_device_fault" -> "为设备 " + device + " 报修：" + str(a, "faultDesc", "（未填写现象）")
                    + "，故障等级 " + str(a, "faultLevel", "MIDDLE");
            case "dispose_defect" -> "将不良单 " + str(a, "defectNo", "?") + " 判定为 "
                    + defectTypeText(str(a, "handleType", ""))
                    + (str(a, "remark", "").isBlank() ? "" : "，备注：" + str(a, "remark", ""));
            default -> code;
        };
    }

    public static String defectTypeText(String type) {
        return switch (type == null ? "" : type) {
            case MesConst.Defect.TYPE_REPAIR -> "返修";
            case MesConst.Defect.TYPE_SCRAP -> "报废";
            case MesConst.Defect.TYPE_CONCESSION -> "让步接收";
            default -> type;
        };
    }

    /** 参数缺失检查，返回缺失的槽位名（中文），空列表表示齐全 */
    public List<String> missingSlots(String code, Map<String, Object> args) {
        AiCapability c = of(code);
        List<String> missing = new ArrayList<>();
        if (c == null) {
            return missing;
        }
        for (String slot : c.getSlots()) {
            if (str(args, slot, "").isBlank()) {
                missing.add(slotText(slot));
            }
        }
        return missing;
    }

    public static String slotText(String slot) {
        return switch (slot == null ? "" : slot) {
            case "alarmId" -> "告警编号";
            case "deviceCode" -> "设备编号";
            case "faultDesc" -> "故障现象";
            case "defectNo" -> "不良单号";
            case "handleType" -> "处置方式（返修/报废/让步接收）";
            default -> slot;
        };
    }

    /** 能力清单的对外结构（前端"能力与权限"面板） */
    public Map<String, Object> describe(AiCapability c, String role) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("code", c.getCode());
        item.put("label", c.getLabel());
        item.put("level", c.getLevel());
        item.put("levelText", levelText(c.getLevel()));
        item.put("confirm", c.isConfirm());
        item.put("hint", c.getHint());
        item.put("roles", c.getRoles().stream().map(AiCapabilityRegistry::roleText).toList());
        item.put("allowed", allow(c.getCode(), role));
        return item;
    }

    private static String str(Map<String, Object> map, String key) {
        Object v = map == null ? null : map.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static String str(Map<String, Object> args, String key, String def) {
        Object v = args == null ? null : args.get(key);
        return v == null || String.valueOf(v).isBlank() ? def : String.valueOf(v);
    }
}