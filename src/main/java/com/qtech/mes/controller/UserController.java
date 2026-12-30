package com.qtech.mes.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.qtech.mes.common.BaseCrudController;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.PageQuery;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.SysRole;
import com.qtech.mes.entity.SysUser;
import com.qtech.mes.mapper.SysRoleMapper;
import com.qtech.mes.mapper.SysUserMapper;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/** 用户与角色管理（仅管理员） */
@RestController
@RequestMapping("/api/user")
@RequireRoles("ADMIN")
public class UserController extends BaseCrudController<SysUser, SysUserMapper> {

    private final SysRoleMapper roleMapper;

    public UserController(SysUserMapper mapper, SysRoleMapper roleMapper) {
        super(mapper);
        this.roleMapper = roleMapper;
    }

    @Override
    protected QueryWrapper<SysUser> buildWrapper(PageQuery q) {
        QueryWrapper<SysUser> w = new QueryWrapper<>();
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            w.and(x -> x.like("username", q.getKeyword())
                    .or().like("real_name", q.getKeyword()));
        }
        return w.orderByAsc("id");
    }

    @Override
    @PostMapping
    public R<Long> save(@RequestBody SysUser user) {
        if (user.getUsername() == null || user.getUsername().isBlank()) {
            throw new BizException(400, "账号不能为空");
        }
        Long exists = mapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, user.getUsername()));
        if (exists != null && exists > 0) {
            throw new BizException(400, "账号已存在: " + user.getUsername());
        }
        user.setId(null);
        user.setPassword(AuthService.Pwd.encode(
                user.getPassword() == null || user.getPassword().isBlank() ? "123456" : user.getPassword()));
        user.setStatus(user.getStatus() == null ? 1 : user.getStatus());
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        mapper.insert(user);
        return R.ok("已创建用户，默认密码 123456", user.getId());
    }

    /** 重置密码 */
    @PostMapping("/reset-password")
    public R<Void> resetPassword(@RequestBody SysUser body) {
        SysUser user = mapper.selectById(body.getId());
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        user.setPassword(AuthService.Pwd.encode(
                body.getPassword() == null || body.getPassword().isBlank() ? "123456" : body.getPassword()));
        user.setUpdateTime(LocalDateTime.now());
        mapper.updateById(user);
        return R.ok("密码已重置", null);
    }

    @GetMapping("/roles")
    public R<List<SysRole>> roles() {
        return R.ok(roleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId)));
    }
}
