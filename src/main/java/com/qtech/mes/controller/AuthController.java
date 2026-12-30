package com.qtech.mes.controller;

import com.qtech.mes.common.R;
import com.qtech.mes.security.LoginUser;
import com.qtech.mes.security.UserContext;
import com.qtech.mes.service.AuthService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 登录认证接口 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Data
    public static class LoginBody {
        private String username;
        private String password;
    }

    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody LoginBody body) {
        return R.ok("登录成功", authService.login(body.getUsername(), body.getPassword()));
    }

    @GetMapping("/me")
    public R<LoginUser> me() {
        return R.ok(UserContext.get());
    }
}
