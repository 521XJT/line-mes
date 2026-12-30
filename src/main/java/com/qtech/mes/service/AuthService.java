package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.BizException;
import com.qtech.mes.entity.SysRole;
import com.qtech.mes.entity.SysUser;
import com.qtech.mes.mapper.SysRoleMapper;
import com.qtech.mes.mapper.SysUserMapper;
import com.qtech.mes.security.JwtUtil;
import com.qtech.mes.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 登录认证服务。密码采用简易散列存储（演示用；生产建议 BCrypt）。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final JwtUtil jwtUtil;

    public Map<String, Object> login(String username, String password) {
        if (username == null || password == null) {
            throw new BizException(400, "请输入账号和密码");
        }
        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username.trim()));
        if (user == null) {
            throw new BizException(401, "账号不存在");
        }
        if (!Pwd.matches(password, user.getPassword())) {
            throw new BizException(401, "密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(403, "账号已停用，请联系管理员");
        }

        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, user.getRoleCode()));
        String realName = user.getRealName() == null ? user.getUsername() : user.getRealName();
        user.setLastLoginTime(LocalDateTime.now());
        user.setPassword(null);
        userMapper.updateById(user);

        LoginUser loginUser = new LoginUser(user.getId(), user.getUsername(), realName, user.getRoleCode());
        Map<String, Object> result = new HashMap<>();
        result.put("token", jwtUtil.create(loginUser));
        result.put("user", loginUser);
        result.put("roleName", role == null ? user.getRoleCode() : role.getRoleName());
        result.put("menus", role == null ? "" : role.getMenus());
        return result;
    }

    /** 简易口令散列：演示工程够用，避免明文入库 */
    public static final class Pwd {
        private Pwd() {
        }

        public static String encode(String raw) {
            try {
                var md = java.security.MessageDigest.getInstance("SHA-256");
                byte[] digest = md.digest(("qtech#mes#" + raw).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                for (byte b : digest) {
                    sb.append(String.format("%02x", b));
                }
                return sb.toString();
            } catch (Exception e) {
                throw new BizException("密码加密失败");
            }
        }

        public static boolean matches(String raw, String encoded) {
            return encoded != null && encoded.equalsIgnoreCase(encode(raw));
        }
    }
}
