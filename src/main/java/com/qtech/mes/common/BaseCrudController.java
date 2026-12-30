package com.qtech.mes.common;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 基础数据通用 CRUD 基类：字典类表（物料/产品/工序/设备/缺陷类型…）直接复用，
 * 子类只需要声明 mapper 与查询条件，避免大量重复代码。
 */
public abstract class BaseCrudController<T, M extends BaseMapper<T>> {

    protected final M mapper;

    protected BaseCrudController(M mapper) {
        this.mapper = mapper;
    }

    /** 子类按需重写，实现关键字模糊查询 */
    protected QueryWrapper<T> buildWrapper(PageQuery query) {
        return new QueryWrapper<>();
    }

    @GetMapping("/page")
    public R<PageResult<T>> page(PageQuery query) {
        Page<T> page = mapper.selectPage(new Page<>(query.getPageNum(), query.getPageSize()), buildWrapper(query));
        return R.ok(PageResult.of(page));
    }

    @GetMapping("/list")
    public R<List<T>> list(PageQuery query) {
        query.setPageSize(500);
        return R.ok(mapper.selectList(buildWrapper(query)));
    }

    @GetMapping("/{id}")
    public R<T> get(@PathVariable Long id) {
        return R.ok(mapper.selectById(id));
    }

    @PostMapping
    public R<Long> save(@RequestBody T entity) {
        beforeSave(entity);
        mapper.insert(entity);
        return R.ok("保存成功", getId(entity));
    }

    @PostMapping("/update")
    public R<Void> update(@RequestBody T entity) {
        beforeSave(entity);
        mapper.updateById(entity);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        return R.ok();
    }

    /** 保存前钩子，子类可用于校验或补默认值 */
    protected void beforeSave(T entity) {
    }

    /** 取主键，用于返回新增记录的 id */
    protected Long getId(T entity) {
        try {
            var field = entity.getClass().getDeclaredField("id");
            field.setAccessible(true);
            Object value = field.get(entity);
            return value == null ? null : Long.valueOf(value.toString());
        } catch (Exception e) {
            return null;
        }
    }
}
