package com.qtech.mes.service;

import com.qtech.mes.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Arrays;

/**
 * 操作日志切面：所有 /api 接口自动留痕，满足"所有操作可追溯"的要求。
 */
@Aspect
@Component
@RequiredArgsConstructor
public class OperLogAspect {

    private final OperLogService operLogService;

    @Around("execution(* com.qtech.mes.controller..*(..))")
    public Object around(ProceedingJoinPoint point) throws Throwable {
        long start = System.currentTimeMillis();
        String uri = "";
        String method = "";
        String ip = "";
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            HttpServletRequest request = attrs.getRequest();
            uri = request.getRequestURI();
            method = request.getMethod();
            ip = request.getRemoteAddr();
        }
        if ("GET".equalsIgnoreCase(method) && !uri.contains("/export")) {
            // 查询类接口不写日志，避免日志表膨胀
            return point.proceed();
        }
        Integer code = 200;
        try {
            Object result = point.proceed();
            if (result instanceof com.qtech.mes.common.R<?> r) {
                code = r.getCode();
            }
            return result;
        } catch (Throwable e) {
            code = 500;
            throw e;
        } finally {
            try {
                String params = Arrays.toString(point.getArgs());
                operLogService.save(moduleOf(uri), method + " " + uri, uri, UserContext.operator(),
                        ip, params, code, System.currentTimeMillis() - start);
            } catch (Exception ignore) {
                // 日志失败不影响主流程
            }
        }
    }

    private String moduleOf(String uri) {
        if (uri == null || uri.length() < 6) {
            return "unknown";
        }
        String[] parts = uri.split("/");
        return parts.length > 1 ? parts[parts.length - 1] : "unknown";
    }
}
