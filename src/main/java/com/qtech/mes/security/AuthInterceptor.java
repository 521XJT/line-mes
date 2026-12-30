package com.qtech.mes.security;

import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;

/**
 * 登录 + 角色鉴权拦截器。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        String token = request.getHeader("Authorization");
        if (token == null || token.isBlank()) {
            token = request.getParameter("token");
        }
        if (token == null || token.isBlank()) {
            throw new BizException(401, "未登录，请先登录系统");
        }
        if (token.startsWith("Bearer ")) {
            token = token.substring(7);
        }

        LoginUser user;
        try {
            user = jwtUtil.parse(token);
        } catch (Exception e) {
            throw new BizException(401, "登录已过期，请重新登录");
        }
        UserContext.set(user);

        RequireRoles requireRoles = handlerMethod.getMethodAnnotation(RequireRoles.class);
        if (requireRoles == null) {
            requireRoles = handlerMethod.getBeanType().getAnnotation(RequireRoles.class);
        }
        if (requireRoles != null && !MesConst.Role.ADMIN.equals(user.getRoleCode())) {
            boolean allowed = Arrays.asList(requireRoles.value()).contains(user.getRoleCode());
            if (!allowed) {
                throw new BizException(403, "当前角色无权限执行该操作");
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
