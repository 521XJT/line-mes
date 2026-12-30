package com.qtech.mes.security;

import com.qtech.mes.common.BizException;

/**
 * 当前登录用户（ThreadLocal），业务代码用它记录操作人，保证追溯链完整。
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /** 取当前操作人姓名，取不到时返回占位值 */
    public static String operator() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            return "system";
        }
        return user.getRealName() == null ? user.getUsername() : user.getRealName();
    }

    public static String username() {
        LoginUser user = HOLDER.get();
        return user == null ? "system" : user.getUsername();
    }

    public static String role() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(401, "未登录或登录已过期");
        }
        return user.getRoleCode();
    }
}
