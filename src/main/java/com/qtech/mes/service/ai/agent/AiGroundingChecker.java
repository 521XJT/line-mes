package com.qtech.mes.service.ai.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 防幻觉校验：回答里出现的"数据型数字"必须能在本次工具返回结果里找到。
 *
 * 只校验有数据含义的数字（两位数以上、带小数、带百分号），跳过序号、年份与步骤编号，
 * 避免把"第 3 步"这种也判成幻觉。校验不通过不删改答案，而是在末尾明确标注。
 */
@Component
public class AiGroundingChecker {

    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z0-9_.\\-])(\\d+(?:\\.\\d+)?)(%?)");

    public Result check(String reply, String corpus) {
        if (reply == null || reply.isBlank()) {
            return new Result(true, List.of());
        }
        String data = corpus == null ? "" : corpus;
        Set<String> ungrounded = new LinkedHashSet<>();
        Matcher m = NUMBER.matcher(reply);
        while (m.find()) {
            String token = m.group(1);
            String percent = m.group(2);
            if (!meaningful(token, percent)) {
                continue;
            }
            if (!contains(data, token)) {
                ungrounded.add(token + percent);
            }
            if (ungrounded.size() >= 5) {
                break;
            }
        }
        return new Result(ungrounded.isEmpty(), new ArrayList<>(ungrounded));
    }

    private boolean meaningful(String token, String percent) {
        if (!percent.isEmpty()) {
            return true;
        }
        if (token.contains(".")) {
            return true;
        }
        // 跳过 0-9 的单个数字（多为步骤、条数序号）与 20xx 年份
        int value = Integer.parseInt(token);
        if (value < 10) {
            return false;
        }
        return !(value >= 2000 && value <= 2099);
    }

    private boolean contains(String corpus, String token) {
        if (corpus.contains(token)) {
            return true;
        }
        // 允许 70 与 70.0、5.9 与 5.90 这类等价写法
        if (token.contains(".")) {
            String trimmed = token.replaceAll("0+$", "").replaceAll("\\.$", "");
            return corpus.contains(trimmed);
        }
        return corpus.contains(token + ".0");
    }

    /** 校验结果：grounded=false 时 ungrounded 列出对不上的数字 */
    public record Result(boolean grounded, List<String> ungrounded) {
    }
}
