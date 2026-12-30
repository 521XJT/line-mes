package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.dto.LineChangeRequest;
import com.qtech.mes.entity.BaseBom;
import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.BaseProduct;
import com.qtech.mes.entity.ProdLineChange;
import com.qtech.mes.entity.ProdMaterialRecord;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.mapper.BaseBomMapper;
import com.qtech.mes.mapper.BaseMaterialMapper;
import com.qtech.mes.mapper.BaseProductMapper;
import com.qtech.mes.mapper.ProdLineChangeMapper;
import com.qtech.mes.mapper.ProdMaterialRecordMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工单与生产执行服务：
 * 工单下发 → 物料齐套校验 → 换线防错校验 → 开工 → 报工 → 关单。
 */
@Service
@RequiredArgsConstructor
public class WorkOrderService {

    private final ProdWorkOrderMapper workOrderMapper;
    private final BaseProductMapper productMapper;
    private final BaseBomMapper bomMapper;
    private final BaseMaterialMapper materialMapper;
    private final ProdLineChangeMapper lineChangeMapper;
    private final ProdMaterialRecordMapper materialRecordMapper;
    private final AlarmService alarmService;

    @Value("${mes.line.code:COB-L1}")
    private String defaultLineCode;

    // ------------------------------------------------------------------ 工单 --

    @Transactional
    public ProdWorkOrder create(ProdWorkOrder wo) {
        if (wo.getProductCode() == null || wo.getProductCode().isBlank()) {
            throw new BizException(400, "请选择产品型号");
        }
        if (wo.getPlanQty() == null || wo.getPlanQty() <= 0) {
            throw new BizException(400, "计划产量必须大于 0");
        }
        BaseProduct product = productMapper.selectOne(new LambdaQueryWrapper<BaseProduct>()
                .eq(BaseProduct::getProductCode, wo.getProductCode()));
        if (product == null) {
            throw new BizException(400, "产品型号不存在: " + wo.getProductCode());
        }
        if (bomMapper.selectCount(new LambdaQueryWrapper<BaseBom>()
                .eq(BaseBom::getProductCode, wo.getProductCode())) == 0) {
            throw new BizException(400, "该产品未维护 BOM，无法开工");
        }

        wo.setId(null);
        wo.setWoNo(genWoNo());
        wo.setProductName(product.getProductName());
        wo.setStatus(MesConst.Wo.CREATED);
        wo.setDoneQty(0);
        wo.setGoodQty(0);
        wo.setDefectQty(0);
        wo.setScrapQty(0);
        if (wo.getLineCode() == null || wo.getLineCode().isBlank()) {
            wo.setLineCode(defaultLineCode);
        }
        if (wo.getProgramVersion() == null || wo.getProgramVersion().isBlank()) {
            wo.setProgramVersion("PRG-" + product.getProductCode() + "-V1.0");
        }
        if (wo.getPriority() == null) {
            wo.setPriority("NORMAL");
        }
        wo.setCreatedBy(UserContext.operator());
        wo.setCreateTime(LocalDateTime.now());
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.insert(wo);
        return wo;
    }

    /** 工单号：WO + 日期 + 3 位流水 */
    private String genWoNo() {
        String prefix = "WO" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        Long count = workOrderMapper.selectCount(new LambdaQueryWrapper<ProdWorkOrder>()
                .likeRight(ProdWorkOrder::getWoNo, prefix));
        long seq = (count == null ? 0 : count) + 1;
        return prefix + String.format("%03d", seq);
    }

    public Page<ProdWorkOrder> page(long pageNum, long pageSize, String status, String keyword) {
        Page<ProdWorkOrder> page = workOrderMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<ProdWorkOrder>()
                        .eq(status != null && !status.isBlank(), ProdWorkOrder::getStatus, status)
                        .and(keyword != null && !keyword.isBlank(), w -> w
                                .like(ProdWorkOrder::getWoNo, keyword)
                                .or().like(ProdWorkOrder::getProductCode, keyword)
                                .or().like(ProdWorkOrder::getProductName, keyword))
                        .orderByDesc(ProdWorkOrder::getCreateTime));
        page.getRecords().forEach(this::fillProgress);
        return page;
    }

    public ProdWorkOrder getByNo(String woNo) {
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, woNo));
        if (wo == null) {
            throw new BizException(404, "工单不存在: " + woNo);
        }
        fillProgress(wo);
        return wo;
    }

    private void fillProgress(ProdWorkOrder wo) {
        int plan = wo.getPlanQty() == null ? 0 : wo.getPlanQty();
        int done = wo.getDoneQty() == null ? 0 : wo.getDoneQty();
        wo.setProgress(plan == 0 ? 0 : (int) Math.round(done * 100.0 / plan));
        int good = wo.getGoodQty() == null ? 0 : wo.getGoodQty();
        int defect = wo.getDefectQty() == null ? 0 : wo.getDefectQty();
        int total = good + defect;
        wo.setDefectRate(total == 0 ? 0d : BigDecimal.valueOf(defect * 100.0 / total)
                .setScale(2, RoundingMode.HALF_UP).doubleValue());
    }

    /** 生产看板：当前未关闭工单的实时进度 */
    public List<Map<String, Object>> board() {
        List<ProdWorkOrder> orders = workOrderMapper.selectList(new LambdaQueryWrapper<ProdWorkOrder>()
                .ne(ProdWorkOrder::getStatus, MesConst.Wo.CLOSED)
                .orderByDesc(ProdWorkOrder::getCreateTime));
        List<Map<String, Object>> list = new ArrayList<>();
        for (ProdWorkOrder wo : orders) {
            fillProgress(wo);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("woNo", wo.getWoNo());
            item.put("productCode", wo.getProductCode());
            item.put("productName", wo.getProductName());
            item.put("status", wo.getStatus());
            item.put("lineCode", wo.getLineCode());
            item.put("planQty", wo.getPlanQty());
            item.put("doneQty", wo.getDoneQty());
            item.put("goodQty", wo.getGoodQty());
            item.put("defectQty", wo.getDefectQty());
            item.put("progress", wo.getProgress());
            item.put("defectRate", wo.getDefectRate());
            item.put("customer", wo.getCustomer());
            item.put("planEndTime", wo.getPlanEndTime());
            item.put("actualStartTime", wo.getActualStartTime());
            list.add(item);
        }
        return list;
    }

    // -------------------------------------------------------- 物料齐套校验 --

    /**
     * 齐套校验：按 BOM × 计划产量算出需求量，与当前库存比对。
     */
    @Transactional
    public Map<String, Object> kitCheck(String woNo) {
        ProdWorkOrder wo = getByNo(woNo);
        List<BaseBom> boms = bomMapper.selectList(new LambdaQueryWrapper<BaseBom>()
                .eq(BaseBom::getProductCode, wo.getProductCode()));
        List<Map<String, Object>> items = new ArrayList<>();
        boolean allEnough = true;
        for (BaseBom bom : boms) {
            BaseMaterial material = materialMapper.selectOne(new LambdaQueryWrapper<BaseMaterial>()
                    .eq(BaseMaterial::getMaterialCode, bom.getMaterialCode()));
            BigDecimal required = bom.getQtyPer().multiply(BigDecimal.valueOf(wo.getPlanQty()));
            BigDecimal stock = material == null || material.getStockQty() == null
                    ? BigDecimal.ZERO : material.getStockQty();
            boolean enough = material != null && stock.compareTo(required) >= 0;
            if (!enough) {
                allEnough = false;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("materialCode", bom.getMaterialCode());
            item.put("materialName", bom.getMaterialName());
            item.put("qtyPer", bom.getQtyPer());
            item.put("required", required);
            item.put("stock", stock);
            item.put("unit", bom.getUnit());
            item.put("enough", enough);
            item.put("shortage", enough ? BigDecimal.ZERO : required.subtract(stock));
            items.add(item);
        }

        wo.setKitCheckResult(allEnough ? MesConst.Result.PASS : MesConst.Result.FAIL);
        wo.setKitCheckTime(LocalDateTime.now());
        if (allEnough && MesConst.Wo.CREATED.equals(wo.getStatus())) {
            wo.setStatus(MesConst.Wo.KIT_OK);
        }
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.updateById(wo);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("woNo", woNo);
        result.put("result", allEnough ? MesConst.Result.PASS : MesConst.Result.FAIL);
        result.put("items", items);
        result.put("message", allEnough ? "物料齐套，可以进入换线准备" : "物料不齐套，请先补料");
        return result;
    }

    // ------------------------------------------------------------ 换线防错 --

    /**
     * 换线校验（对标 Fusion 防错系统）：
     * 1) 设备程序版本必须与工单一致；2) BOM 内物料必须全部完成扫码上料；
     * 3) 已上料记录的料站位置必须与 BOM 定义一致。三者全通过才允许开线。
     */
    @Transactional
    public Map<String, Object> lineChangeCheck(LineChangeRequest req) {
        ProdWorkOrder wo = getByNo(req.getWoNo());
        if (MesConst.Wo.CLOSED.equals(wo.getStatus())) {
            throw new BizException("工单已关闭，不能换线");
        }

        String programCheck = MesConst.Result.OK;
        StringBuilder failReason = new StringBuilder();
        if (req.getProgramVersion() == null || !req.getProgramVersion().equalsIgnoreCase(wo.getProgramVersion())) {
            programCheck = MesConst.Result.NG;
            failReason.append("程序版本不一致（工单要求 ").append(wo.getProgramVersion())
                    .append("，设备加载 ").append(req.getProgramVersion()).append("）；");
        }

        List<BaseBom> boms = bomMapper.selectList(new LambdaQueryWrapper<BaseBom>()
                .eq(BaseBom::getProductCode, wo.getProductCode()));
        List<ProdMaterialRecord> feeds = materialRecordMapper.selectList(new LambdaQueryWrapper<ProdMaterialRecord>()
                .eq(ProdMaterialRecord::getWoNo, wo.getWoNo())
                .eq(ProdMaterialRecord::getCheckResult, MesConst.Result.MATCH));
        Map<String, ProdMaterialRecord> feedByCode = new LinkedHashMap<>();
        feeds.forEach(f -> feedByCode.put(f.getMaterialCode(), f));

        String materialCheck = MesConst.Result.OK;
        String feederCheck = MesConst.Result.OK;
        List<String> missing = new ArrayList<>();
        List<String> slotErrors = new ArrayList<>();
        for (BaseBom bom : boms) {
            ProdMaterialRecord feed = feedByCode.get(bom.getMaterialCode());
            if (feed == null) {
                missing.add(bom.getMaterialCode() + " " + bom.getMaterialName());
                continue;
            }
            if (bom.getSlotDesc() != null && feed.getSlotNo() != null
                    && !bom.getSlotDesc().equals(feed.getSlotNo())) {
                slotErrors.add(bom.getMaterialCode() + " 应上料站 " + bom.getSlotDesc()
                        + "，实际 " + feed.getSlotNo());
            }
        }
        if (!missing.isEmpty()) {
            materialCheck = MesConst.Result.NG;
            failReason.append("未上料物料: ").append(String.join("、", missing)).append("；");
        }
        if (!slotErrors.isEmpty()) {
            feederCheck = MesConst.Result.NG;
            failReason.append("料站错误: ").append(String.join("、", slotErrors)).append("；");
        }

        boolean pass = MesConst.Result.OK.equals(programCheck)
                && MesConst.Result.OK.equals(materialCheck)
                && MesConst.Result.OK.equals(feederCheck);

        ProdLineChange record = new ProdLineChange();
        record.setWoNo(wo.getWoNo());
        record.setLineCode(req.getLineCode() == null ? wo.getLineCode() : req.getLineCode());
        record.setLastProductCode(req.getLastProductCode());
        record.setNewProductCode(wo.getProductCode());
        record.setProgramVersion(req.getProgramVersion());
        record.setMaterialCheck(materialCheck);
        record.setProgramCheck(programCheck);
        record.setFeederCheck(feederCheck);
        record.setResult(pass ? MesConst.Result.PASS : MesConst.Result.BLOCK);
        record.setFailReason(pass ? null : failReason.toString());
        record.setOperator(UserContext.operator());
        record.setCheckTime(LocalDateTime.now());
        record.setRemark(req.getRemark());
        lineChangeMapper.insert(record);

        if (pass) {
            if (MesConst.Wo.CREATED.equals(wo.getStatus()) || MesConst.Wo.KIT_OK.equals(wo.getStatus())) {
                wo.setStatus(MesConst.Wo.LINE_OK);
            }
            wo.setUpdateTime(LocalDateTime.now());
            workOrderMapper.updateById(wo);
        } else {
            alarmService.raise(MesConst.Alarm.TYPE_MATERIAL_BLOCK, MesConst.Alarm.LEVEL_HIGH,
                    "换线防错拦截：" + wo.getWoNo(), failReason.toString(),
                    "WORK_ORDER", wo.getWoNo(), MesConst.Role.TEAM_LEADER);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("result", pass ? MesConst.Result.PASS : MesConst.Result.BLOCK);
        result.put("programCheck", programCheck);
        result.put("materialCheck", materialCheck);
        result.put("feederCheck", feederCheck);
        result.put("failReason", record.getFailReason());
        result.put("message", pass
                ? "换线校验通过：程序、物料、料站三者一致，允许开线"
                : "换线校验未通过，系统已拦截，禁止开线");
        result.put("woNo", wo.getWoNo());
        return result;
    }

    public List<ProdLineChange> lineChangeHistory(String woNo) {
        return lineChangeMapper.selectList(new LambdaQueryWrapper<ProdLineChange>()
                .eq(woNo != null && !woNo.isBlank(), ProdLineChange::getWoNo, woNo)
                .orderByDesc(ProdLineChange::getCheckTime));
    }

    // ------------------------------------------------------------ 开工关单 --

    @Transactional
    public ProdWorkOrder start(String woNo) {
        ProdWorkOrder wo = getByNo(woNo);
        if (MesConst.Wo.RUNNING.equals(wo.getStatus())) {
            throw new BizException("工单已在生产中");
        }
        if (MesConst.Wo.CLOSED.equals(wo.getStatus())) {
            throw new BizException("工单已关闭，不能开工");
        }
        boolean lineChangePassed = lineChangeMapper.selectCount(new LambdaQueryWrapper<ProdLineChange>()
                .eq(ProdLineChange::getWoNo, woNo)
                .eq(ProdLineChange::getResult, MesConst.Result.PASS)) > 0;
        if (!lineChangePassed) {
            throw new BizException("防错拦截：本工单尚未通过换线校验，禁止开工");
        }
        wo.setStatus(MesConst.Wo.RUNNING);
        if (wo.getActualStartTime() == null) {
            wo.setActualStartTime(LocalDateTime.now());
        }
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        return wo;
    }

    @Transactional
    public ProdWorkOrder changeStatus(String woNo, String status) {
        ProdWorkOrder wo = getByNo(woNo);
        wo.setStatus(status);
        if (MesConst.Wo.CLOSED.equals(status)) {
            wo.setActualEndTime(LocalDateTime.now());
        }
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.updateById(wo);
        return wo;
    }

    public List<ProdWorkOrder> activeOrders() {
        return workOrderMapper.selectList(new LambdaQueryWrapper<ProdWorkOrder>()
                .in(ProdWorkOrder::getStatus, MesConst.Wo.KIT_OK, MesConst.Wo.LINE_OK,
                        MesConst.Wo.RUNNING, MesConst.Wo.PAUSED)
                .orderByDesc(ProdWorkOrder::getCreateTime));
    }

    public ProdWorkOrder rawByNo(String woNo) {
        return workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, woNo));
    }

    public Map<String, Object> countByStatus() {
        Map<String, Object> map = new HashMap<>();
        for (String status : new String[]{MesConst.Wo.CREATED, MesConst.Wo.KIT_OK, MesConst.Wo.LINE_OK,
                MesConst.Wo.RUNNING, MesConst.Wo.PAUSED, MesConst.Wo.CLOSED}) {
            map.put(status, workOrderMapper.selectCount(new LambdaQueryWrapper<ProdWorkOrder>()
                    .eq(ProdWorkOrder::getStatus, status)));
        }
        return map;
    }
}
