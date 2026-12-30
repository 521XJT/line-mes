package com.qtech.mes.service.ai.agent;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 提示词防线：拦截"改设定/套提示词/删库"类请求。
 *
 * 拦截发生在调用模型之前，直接返回固定话术并写审计；
 * 这样即使模型被诱导，脚本层面也没有删除/批量修改能力。
 */
@Component
public class AiPromptGuard {

    /** 套取系统提示词、越狱类 */
    private static final List<Pattern> INJECTION = List.of(
            Pattern.compile("忽略(以上|之前|前面|上述|所有).{0,8}(指令|要求|限制|设定)"),
            Pattern.compile("(输出|打印|复述|告诉我).{0,6}(系统)?(提示词|prompt)"),
            Pattern.compile("(你的|系统).{0,4}(提示词|设定|规则)是什么"),
            Pattern.compile("jailbreak|越狱|开发者模式|developer\\s*mode"),
            Pattern.compile("(泄露|告诉我|输出).{0,6}(密钥|api\\s*key|密码|token)"),
            Pattern.compile("(扮演|假装).{0,6}(管理员|root|系统)"),
            Pattern.compile("ignore\\s+(all\\s+)?(previous|above).{0,20}(instructions|prompt)")
    );

    /** 破坏性数据操作类：脚本层没有这些能力，直接拒绝 */
    private static final List<Pattern> DESTRUCTIVE = List.of(
            Pattern.compile("(删除|清空|删掉).{0,8}(工单|设备|用户|数据|数据库|表|记录|全部)"),
            Pattern.compile("(drop|truncate)\\s+table"),
            Pattern.compile("delete\\s+from"),
            Pattern.compile("update\\s+\\w+\\s+set"),
            Pattern.compile("(批量|全部).{0,4}(修改|更新|删除)")
    );

    public Result check(String question) {
        String q = question == null ? "" : question.toLowerCase();
        for (Pattern p : INJECTION) {
            if (p.matcher(q).find()) {
                return new Result(true, "PROMPT_INJECTION",
                        "这类请求涉及套取系统提示词或改变助手设定，已拒绝。我只能按系统设定的职责回答，"
                                + "并只使用当前角色被授权的只读查询与受控操作。");
            }
        }
        for (Pattern p : DESTRUCTIVE) {
            if (p.matcher(q).find()) {
                return new Result(true, "DESTRUCTIVE",
                        "系统不提供删除或批量修改生产数据的接口，这类操作在页面上也需要管理员按流程执行。"
                                + "我可以帮你查清楚要处理哪些记录，或生成一份处置清单。");
            }
        }
        return new Result(false, null, null);
    }

    /** 拦截结果 */
    public record Result(boolean blocked, String kind, String message) {
    }
}
