package com.qtech.mes.service.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 本地知识库：把系统操作说明与产线工艺知识内置到系统里，
 * 即使没有配置任何在线模型、甚至完全断网，点开助手也能得到可用的回答。
 *
 * 检索方式：中文二元切分 + 关键词加权打分（标题 > 关键词 > 正文）。
 */
@Service
public class AiKnowledgeBase {

    @Data
    @AllArgsConstructor
    public static class Entry {
        private String id;
        private String title;
        private String category;
        private List<String> keywords;
        private String content;
        private Integer score;
    }

    private final List<Entry> entries = new ArrayList<>();

    public AiKnowledgeBase() {
        add("KB-01", "创建工单并开工的完整步骤", "工单管理",
                List.of("工单", "开工", "建单", "齐套", "工序", "流程"),
                "1) 工单管理 → 新建工单，选择产品型号、计划产量、客户与计划时间；\n"
                        + "2) 点『齐套校验』，系统按 BOM × 计划产量核对库存，缺料会列出缺口；\n"
                        + "3) 点『换线校验』，填写设备实际加载的程序版本，系统比对程序版本、BOM 物料、料站位置；\n"
                        + "4) 校验通过后点『开工』（未通过换线校验的工单会被拒绝开工）；\n"
                        + "5) 点『开工建码』批量生成产品二维码，之后即可扫码过站。");
        add("KB-02", "换线防错校验（对标 Fusion 防错）", "物料防错",
                List.of("换线", "防错", "程序版本", "料站", "Fusion", "拦截"),
                "换线校验会比对三件事：① 设备程序版本是否与工单要求一致；② BOM 内物料是否已全部扫码上料；"
                        + "③ 已上料料站位置是否与 BOM 定义一致。任一不符，系统写 BLOCK 记录并发高优先级告警，"
                        + "同时阻止工单开工。可以在『工单管理 → 换线防错记录』里查看历史校验结果与拦截原因。");
        add("KB-03", "扫码过站的操作与拦截规则", "扫码过站",
                List.of("过站", "扫码", "跳工序", "重复过站", "拦截", "SN", "二维码"),
                "在『扫码过站』页扫描产品二维码，系统会自动带出当前应过的工序。三条硬规则：\n"
                        + "① 不能跳工序——选后面的工序提交会提示『该产品当前应经过[X]』；\n"
                        + "② 不能重复过站——同一产品同一工序第二次提交会被拒绝；\n"
                        + "③ 不良必须先处置——判 FAIL 后产品进入待处理，需 QC 判定返修并放行后才能重投。\n"
                        + "过站成功后页面会大字提示下一道工序。");
        add("KB-04", "不良品处理流程（返修/报废/让步）", "品质管理",
                List.of("不良", "返修", "报废", "让步", "处置", "闭环", "5Why"),
                "过站判 FAIL 或检验判 NG 时，系统自动生成不良单并通知 QC。QC 在『品质管理 → 不良管理与闭环』中：\n"
                        + "① 处置：选择返修 / 报废 / 让步接收。返修会把在制品标记为返修中，操作员可重新过站复测；"
                        + "报废会终止流转并计入工单报废数；\n"
                        + "② 5Why：逐层填写为什么，得出根本原因与改善对策，指定责任人与期限；\n"
                        + "③ 验证闭环：改善有效后登记验证结论，问题闭环。");
        add("KB-05", "如何做全链路追溯", "全链路追溯",
                List.of("追溯", "履历", "批次", "反查", "SN", "客户投诉"),
                "『全链路追溯』页输入产品二维码即可看到：所属工单、使用的物料批次、每道工序的操作人与设备、"
                        + "进站出站时间、检测记录、不良与返修记录，以及系统自动给出的追溯结论。\n"
                        + "如果怀疑是来料问题，用同页的『批次反查』输入物料批次号，可直接列出受影响的工单范围。");
        add("KB-06", "SPC 管制图怎么看", "品质管理",
                List.of("SPC", "管制图", "UCL", "LCL", "Cpk", "判异", "过程能力"),
                "管制图上的 CL 是中心线（均值），UCL/LCL 是由过程波动算出的 3σ 控制限，"
                        + "USL/LSL 是产品规格限——控制限说明过程稳不稳，规格限说明产品合不合格。\n"
                        + "系统会按四条规则判异：单点超出 3σ、连续 7 点在同侧、连续 7 点单调、连续 3 点中 2 点超 2σ；"
                        + "另外超出规格限的点也会单独提示。Cpk ≥1.33 表示过程能力充足，<1.0 需要立即改善。");
        add("KB-07", "不良柏拉图（QC 七大手法）", "品质管理",
                List.of("柏拉图", "pareto", "TOP", "关键少数", "不良排行"),
                "柏拉图把不良现象按数量从多到少排列，并叠加累计占比曲线。虚线是 80% 关键少数线，"
                        + "落在该线左侧的少数几类问题通常就是改善重点。系统同时给出各工序的不良分布，便于定位瓶颈工序。");
        add("KB-08", "设备点检、保养与故障报修", "设备管理",
                List.of("点检", "保养", "故障", "报修", "停机", "OEE"),
                "① 点检：『设备管理 → 设备点检』点『生成今日点检任务』，按设备点检周期自动生成，操作员填报，判 NG 会自动通知设备工程师；\n"
                        + "② 保养：按保养周期推算（贴片机每月清洁过滤器、每半年加润滑油；焊线机劈刀寿命 350 万次），到期生成任务；\n"
                        + "③ 故障：上报后设备自动置为故障态并通知工程师，处理完成登记闭环，系统自动计算停机时长。");
        add("KB-09", "OEE 是怎么算出来的", "设备管理",
                List.of("OEE", "稼动率", "性能", "良率", "设备效率"),
                "OEE = 稼动率 × 性能 × 良率。稼动率 = 实际运行时间 ÷ 计划时间；"
                        + "性能 = 理论节拍 × 产量 ÷ 实际运行时间；良率 = 良品数 ÷ 总产量。\n"
                        + "系统的产量取自当日过站记录，停机时间取自故障记录，点『自动计算今日 OEE』即可生成，无需手工汇总。");
        add("KB-10", "5S 问题整改闭环流程", "5S 整改",
                List.of("5S", "整改", "上报", "指派", "审核", "逾期", "闭环"),
                "流程：上报（拍照描述）→ 班组长指派责任人与整改期限 → 责任人提交整改说明与照片 → 现场复查 → "
                        + "审核（通过闭环 / 驳回重整改 / 降级调整）。超过整改期限未闭环，系统会自动标记逾期并告警。");
        add("KB-11", "等离子清洗为什么要 4 小时时效", "工艺知识",
                List.of("等离子", "PLASMA", "时效", "水滴角", "活化", "4小时"),
                "等离子清洗通过放电产生等离子体，去除有机残留并活化表面，清洗后水滴角由 70~80 度降到 20 度以内，"
                        + "粘接强度显著提升。但表面活性会随时间衰减，车间要求清洗后 4 小时内完成后续点胶/贴合工序，"
                        + "否则可能出现镜头脱落等可靠性问题。系统把这道工序的时效设为 240 分钟，超期会自动告警并要求增加复检。");
        add("KB-12", "焊线（BSOB）的关键控制点", "工艺知识",
                List.of("焊线", "BSOB", "金线", "拉力", "劈刀", "温度", "功率"),
                "焊线采用球-线-球的 BSOB 模式，金线拉力要求 ≥6gf（系统监控目标 8gf），焊接温度不得超过 120℃ 以免热固胶失效，"
                        + "功率以 mA 计量。劈刀（陶瓷毛细管）寿命约 350 万次焊接，到期设备自动报警停机。"
                        + "这些都是 SPC 监控参数，可在『品质管理 → SPC 管制图』查看趋势与判异。");
        add("KB-13", "AA 主动对准精度与判定", "工艺知识",
                List.of("AA", "主动对准", "CPS", "光学中心", "调焦", "UV固化"),
                "AA（Active Alignment）通过六自由度（X/Y/Z/Tilt/旋转/跳动）实时调整镜头与传感器相对位置，"
                        + "补偿装配公差，使 0.8 视场四角 CPS 曲线尽量重合。评价指标包括 CPS 对比度分数与光学中心偏差"
                        + "（要求控制在 ±3 像素、约 2.4μm 以内）。偏差超标会判为光学中心偏移不良，需返修或报废。");
        add("KB-14", "物料上料防错的判断逻辑", "物料防错",
                List.of("上料", "防错", "错料", "BOM", "批次", "库存"),
                "扫码上料时系统依次判断：① 物料编码是否在工单 BOM 内（不在则拦截，提示疑似错料）；"
                        + "② 实际料站是否与 BOM 定义的应上料站一致；③ 库存是否充足。全部通过才记账并扣库存，"
                        + "否则写拦截记录并向班组长告警。上料记录可以在『物料防错 → 上料记录』中按工单或结果筛选。");
        add("KB-15", "角色权限说明", "系统使用",
                List.of("权限", "角色", "管理员", "班组长", "操作员", "QC", "工程师"),
                "系统有 5 种角色：系统管理员（全部功能与基础数据）、班组长（工单、换线校验、5S 审核）、"
                        + "产线操作员（扫码过站、上料扫码、点检填报、问题上报）、QC 质检（检测录入、不良判定、SPC）、"
                        + "设备工程师（保养、故障处理、OEE）。菜单会按角色自动隐藏无权限项，接口层也会拦截越权调用。");
        add("KB-16", "常见问题排查", "系统使用",
                List.of("问题", "报错", "登录", "无数据", "打不开", "排错"),
                "① 登录失败：账号密码默认 123456，超过 12 小时需重新登录；\n"
                        + "② 页面没有数据：演示库可用『基础数据 → 重置演示数据』恢复；\n"
                        + "③ 防错拦截：按提示核对物料编码、料站位置、程序版本，拦截记录会同步给班组长；\n"
                        + "④ 端口被占用：启动时加 --server.port=9000；\n"
                        + "⑤ 想接真实设备：把『模拟设备上报数据』接口替换为 PLC 采集即可，业务逻辑不用改。");
    }

    private void add(String id, String title, String category, List<String> keywords, String content) {
        entries.add(new Entry(id, title, category, keywords, content, 0));
    }

    public List<Entry> all() {
        return entries;
    }

    /** 关键词检索，返回得分最高的若干条 */
    public List<Entry> search(String query, int limit) {
        List<Entry> result = new ArrayList<>();
        if (query == null || query.isBlank()) {
            return result;
        }
        String q = query.trim();
        Set<String> tokens = tokenize(q);
        for (Entry e : entries) {
            int score = 0;
            for (String token : tokens) {
                if (token.length() < 2) {
                    continue;
                }
                if (e.getTitle().toLowerCase().contains(token)) {
                    score += 6;
                }
                for (String kw : e.getKeywords()) {
                    if (kw.toLowerCase().contains(token) || token.contains(kw.toLowerCase())) {
                        score += 4;
                        break;
                    }
                }
                if (e.getContent().toLowerCase().contains(token)) {
                    score += 1;
                }
                if (q.contains(kw(e.getTitle()))) {
                    score += 2;
                }
            }
            if (score > 0) {
                result.add(new Entry(e.getId(), e.getTitle(), e.getCategory(), e.getKeywords(), e.getContent(), score));
            }
        }
        result.sort((a, b) -> b.getScore() - a.getScore());
        return result.size() > limit ? result.subList(0, limit) : result;
    }

    private String kw(String title) {
        return title.length() > 6 ? title.substring(0, 6) : title;
    }

    /** 中文按二元切分 + 英文/数字整词，够用且不引入额外分词依赖 */
    private Set<String> tokenize(String text) {
        Set<String> tokens = new LinkedHashSet<>();
        String lower = text.toLowerCase();
        for (String word : lower.split("[^0-9a-zA-Z\\u4e00-\\u9fa5]+")) {
            if (word.isBlank()) {
                continue;
            }
            if (word.matches("[0-9a-zA-Z]+")) {
                tokens.add(word);
                continue;
            }
            if (word.length() <= 2) {
                tokens.add(word);
                continue;
            }
            for (int i = 0; i < word.length() - 1; i++) {
                tokens.add(word.substring(i, i + 2));
            }
        }
        tokens.addAll(Arrays.asList(lower.split("\\s+")));
        return tokens;
    }
}
