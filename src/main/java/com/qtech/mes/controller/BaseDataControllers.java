package com.qtech.mes.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.qtech.mes.common.BaseCrudController;
import com.qtech.mes.common.PageQuery;
import com.qtech.mes.entity.BaseBom;
import com.qtech.mes.entity.BaseDefect;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.BaseMaterialBatch;
import com.qtech.mes.entity.BaseProcess;
import com.qtech.mes.entity.BaseProduct;
import com.qtech.mes.entity.BaseProductRoute;
import com.qtech.mes.entity.BaseSpcParam;
import com.qtech.mes.mapper.BaseBomMapper;
import com.qtech.mes.mapper.BaseDefectMapper;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.BaseMaterialBatchMapper;
import com.qtech.mes.mapper.BaseMaterialMapper;
import com.qtech.mes.mapper.BaseProcessMapper;
import com.qtech.mes.mapper.BaseProductMapper;
import com.qtech.mes.mapper.BaseProductRouteMapper;
import com.qtech.mes.mapper.BaseSpcParamMapper;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基础数据管理接口集合。
 * 这一组表都是"字典型"数据，直接复用 BaseCrudController 的通用增删改查。
 * （多个小控制器放在同一个文件里便于阅读，每个类仍是独立的 Spring Bean）
 */
public final class BaseDataControllers {

    private BaseDataControllers() {
    }

    /** 物料档案 */
    @RestController
    @RequestMapping("/api/material")
    public static class MaterialController extends BaseCrudController<BaseMaterial, BaseMaterialMapper> {
        public MaterialController(BaseMaterialMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseMaterial> buildWrapper(PageQuery q) {
            QueryWrapper<BaseMaterial> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("material_code", q.getKeyword())
                        .or().like("material_name", q.getKeyword())
                        .or().like("spec", q.getKeyword()));
            }
            return w.orderByAsc("material_code");
        }
    }

    /** 物料批次 */
    @RestController
    @RequestMapping("/api/material-batch")
    public static class MaterialBatchController
            extends BaseCrudController<BaseMaterialBatch, BaseMaterialBatchMapper> {
        public MaterialBatchController(BaseMaterialBatchMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseMaterialBatch> buildWrapper(PageQuery q) {
            QueryWrapper<BaseMaterialBatch> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("batch_no", q.getKeyword())
                        .or().like("material_code", q.getKeyword()));
            }
            return w.orderByDesc("receive_time");
        }
    }

    /** 产品档案 */
    @RestController
    @RequestMapping("/api/product")
    public static class ProductController extends BaseCrudController<BaseProduct, BaseProductMapper> {
        public ProductController(BaseProductMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseProduct> buildWrapper(PageQuery q) {
            QueryWrapper<BaseProduct> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("product_code", q.getKeyword())
                        .or().like("product_name", q.getKeyword()));
            }
            return w.orderByAsc("product_code");
        }
    }

    /** 产品 BOM */
    @RestController
    @RequestMapping("/api/bom")
    public static class BomController extends BaseCrudController<BaseBom, BaseBomMapper> {
        public BomController(BaseBomMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseBom> buildWrapper(PageQuery q) {
            QueryWrapper<BaseBom> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.eq("product_code", q.getKeyword());
            }
            return w.orderByAsc("product_code").orderByAsc("id");
        }
    }

    /** 工序档案 */
    @RestController
    @RequestMapping("/api/process")
    public static class ProcessController extends BaseCrudController<BaseProcess, BaseProcessMapper> {
        public ProcessController(BaseProcessMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseProcess> buildWrapper(PageQuery q) {
            QueryWrapper<BaseProcess> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("process_code", q.getKeyword())
                        .or().like("process_name", q.getKeyword()));
            }
            return w.orderByAsc("seq_no");
        }
    }

    /** 产品工艺路线 */
    @RestController
    @RequestMapping("/api/product-route")
    public static class ProductRouteController
            extends BaseCrudController<BaseProductRoute, BaseProductRouteMapper> {
        public ProductRouteController(BaseProductRouteMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseProductRoute> buildWrapper(PageQuery q) {
            QueryWrapper<BaseProductRoute> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.eq("product_code", q.getKeyword());
            }
            return w.orderByAsc("product_code").orderByAsc("seq_no");
        }
    }

    /** 设备台账 */
    @RestController
    @RequestMapping("/api/device-base")
    public static class DeviceController extends BaseCrudController<BaseDevice, BaseDeviceMapper> {
        public DeviceController(BaseDeviceMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseDevice> buildWrapper(PageQuery q) {
            QueryWrapper<BaseDevice> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("device_code", q.getKeyword())
                        .or().like("device_name", q.getKeyword()));
            }
            if (q.getStatus() != null && !q.getStatus().isBlank()) {
                w.eq("status", q.getStatus());
            }
            return w.orderByAsc("device_code");
        }
    }

    /** 不良现象字典 */
    @RestController
    @RequestMapping("/api/defect-type")
    public static class DefectTypeController extends BaseCrudController<BaseDefect, BaseDefectMapper> {
        public DefectTypeController(BaseDefectMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseDefect> buildWrapper(PageQuery q) {
            QueryWrapper<BaseDefect> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("defect_code", q.getKeyword())
                        .or().like("defect_name", q.getKeyword())
                        .or().eq("process_code", q.getKeyword()));
            }
            return w.orderByAsc("process_code");
        }
    }

    /** SPC 参数定义 */
    @RestController
    @RequestMapping("/api/spc-param")
    public static class SpcParamController extends BaseCrudController<BaseSpcParam, BaseSpcParamMapper> {
        public SpcParamController(BaseSpcParamMapper mapper) {
            super(mapper);
        }

        @Override
        protected QueryWrapper<BaseSpcParam> buildWrapper(PageQuery q) {
            QueryWrapper<BaseSpcParam> w = new QueryWrapper<>();
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                w.and(x -> x.like("param_code", q.getKeyword())
                        .or().like("param_name", q.getKeyword()));
            }
            return w.orderByAsc("process_code");
        }
    }
}
