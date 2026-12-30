package com.qtech.mes.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口角色权限注解，例如 @RequireRoles({MesConst.Role.QC})。
 * 不写注解表示登录即可访问；ADMIN 角色默认拥有全部权限。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRoles {

    String[] value();
}
