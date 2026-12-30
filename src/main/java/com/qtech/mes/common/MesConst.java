package com.qtech.mes.common;

/**
 * 业务枚举常量集中定义，避免魔法字符串散落各处。
 */
public final class MesConst {

    private MesConst() {
    }

    /** 角色 */
    public static final class Role {
        public static final String ADMIN = "ADMIN";
        public static final String TEAM_LEADER = "TEAM_LEADER";
        public static final String OPERATOR = "OPERATOR";
        public static final String QC = "QC";
        public static final String EQUIPMENT_ENGINEER = "EQUIPMENT_ENGINEER";

        private Role() {
        }
    }

    /** 工单状态 */
    public static final class Wo {
        public static final String CREATED = "CREATED";       // 已创建，待齐套校验
        public static final String KIT_OK = "KIT_OK";          // 齐套校验通过，待换线
        public static final String LINE_OK = "LINE_OK";        // 换线校验通过，可开工
        public static final String RUNNING = "RUNNING";        // 生产中
        public static final String PAUSED = "PAUSED";          // 暂停
        public static final String CLOSED = "CLOSED";          // 已完工

        private Wo() {
        }
    }

    /** 在制品状态 */
    public static final class Wip {
        public static final String WAITING = "WAITING";        // 待加工（在该工序等待）
        public static final String PROCESSING = "PROCESSING";  // 加工中
        public static final String DEFECT = "DEFECT";          // 不良待处理
        public static final String REPAIR = "REPAIR";          // 返修中
        public static final String SCRAP = "SCRAP";            // 已报废
        public static final String FINISHED = "FINISHED";      // 已完工

        private Wip() {
        }
    }

    /** 过站/检验结果 */
    public static final class Result {
        public static final String PASS = "PASS";
        public static final String FAIL = "FAIL";
        public static final String MATCH = "MATCH";            // 防错比对一致
        public static final String BLOCK = "BLOCK";            // 防错拦截
        public static final String OK = "OK";
        public static final String NG = "NG";

        private Result() {
        }
    }

    /** 不良处理状态 */
    public static final class Defect {
        public static final String OPEN = "OPEN";
        public static final String HANDLING = "HANDLING";
        public static final String CLOSED = "CLOSED";

        public static final String TYPE_REPAIR = "REPAIR";      // 返修
        public static final String TYPE_SCRAP = "SCRAP";        // 报废
        public static final String TYPE_CONCESSION = "CONCESSION"; // 让步接收

        private Defect() {
        }
    }

    /** 5S 问题状态 */
    public static final class Fives {
        public static final String REPORTED = "REPORTED";      // 已上报，待指派
        public static final String ASSIGNED = "ASSIGNED";      // 已指派，待整改
        public static final String SUBMITTED = "SUBMITTED";    // 已提交整改，待复查
        public static final String REVIEWED = "REVIEWED";      // 已复查，待审核
        public static final String CLOSED = "CLOSED";          // 审核通过，闭环
        public static final String REJECTED = "REJECTED";      // 审核驳回

        private Fives() {
        }
    }

    /** 告警 */
    public static final class Alarm {
        public static final String UNREAD = "UNREAD";
        public static final String READ = "READ";
        public static final String HANDLED = "HANDLED";

        public static final String LEVEL_HIGH = "HIGH";
        public static final String LEVEL_MIDDLE = "MIDDLE";
        public static final String LEVEL_LOW = "LOW";

        public static final String TYPE_DEVICE_FAULT = "DEVICE_FAULT";
        public static final String TYPE_MAINTAIN_DUE = "MAINTAIN_DUE";
        public static final String TYPE_CHECK_DUE = "CHECK_DUE";
        public static final String TYPE_DEFECT_RATE = "DEFECT_RATE";
        public static final String TYPE_FIVES_OVERDUE = "FIVES_OVERDUE";
        public static final String TYPE_MATERIAL_BLOCK = "MATERIAL_BLOCK";
        public static final String TYPE_SPC_OUT = "SPC_OUT_OF_CONTROL";
        public static final String TYPE_TIME_LIMIT = "PROCESS_TIME_LIMIT";

        private Alarm() {
        }
    }
}
