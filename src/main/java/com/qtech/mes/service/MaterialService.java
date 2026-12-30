package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.qtech.mes.common.BizException;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.dto.MaterialFeedRequest;
import com.qtech.mes.entity.BaseBom;
import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.BaseMaterialBatch;
import com.qtech.mes.entity.ProdMaterialRecord;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.mapper.BaseBomMapper;
import com.qtech.mes.mapper.BaseMaterialBatchMapper;
import com.qtech.mes.mapper.BaseMaterialMapper;
import com.qtech.mes.mapper.ProdMaterialRecordMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.security.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物料管理与防错服务。
 *
 * 防错核心：上料扫码时系统自动比对工单 BOM，物料不在 BOM 内或料站不符直接拦截，
 * 从源头避免"错料上料"（这是工厂最怕的质量事故之一）。
 */
@Service
@RequiredArgsConstructor
public class MaterialService {

    private final BaseMaterialMapper materialMapper;
    private final BaseMaterialBatchMapper batchMapper;
    private final BaseBomMapper bomMapper;
    private final ProdMaterialRecordMapper recordMapper;
    private final ProdWorkOrderMapper workOrderMapper;
    private final AlarmService alarmService;

    /**
     * 扫码上料：比对 BOM + 料站 + 库存，返回 MATCH / BLOCK。
     */
    @Transactional
    public Map<String, Object> feed(MaterialFeedRequest req) {
        if (req.getWoNo() == null || req.getMaterialCode() == null) {
            throw new BizException(400, "工单号与物料编码不能为空");
        }
        ProdWorkOrder wo = workOrderMapper.selectOne(new LambdaQueryWrapper<ProdWorkOrder>()
                .eq(ProdWorkOrder::getWoNo, req.getWoNo()));
        if (wo == null) {
            throw new BizException(404, "工单不存在: " + req.getWoNo());
        }
        BaseMaterial material = materialMapper.selectOne(new LambdaQueryWrapper<BaseMaterial>()
                .eq(BaseMaterial::getMaterialCode, req.getMaterialCode()));

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("woNo", wo.getWoNo());
        resp.put("materialCode", req.getMaterialCode());
        resp.put("materialName", material == null ? null : material.getMaterialName());

        String blockReason = null;
        BaseBom bom = null;
        if (material == null) {
            blockReason = "物料编码 " + req.getMaterialCode() + " 不存在于物料档案，疑似错料";
        } else {
            bom = bomMapper.selectOne(new LambdaQueryWrapper<BaseBom>()
                    .eq(BaseBom::getProductCode, wo.getProductCode())
                    .eq(BaseBom::getMaterialCode, req.getMaterialCode()));
            if (bom == null) {
                blockReason = "物料 " + material.getMaterialName() + " 不在产品 "
                        + wo.getProductCode() + " 的 BOM 中，禁止上料";
            } else if (bom.getSlotDesc() != null && req.getSlotNo() != null
                    && !bom.getSlotDesc().equals(req.getSlotNo())) {
                blockReason = "料站错误：该物料应上到 " + bom.getSlotDesc() + "，实际扫到 " + req.getSlotNo();
            }
        }

        BigDecimal reelQty = req.getReelQty() == null ? BigDecimal.ZERO : req.getReelQty();
        if (blockReason == null && material.getStockQty() != null
                && material.getStockQty().compareTo(reelQty) < 0) {
            blockReason = "库存不足：当前库存 " + material.getStockQty() + "，本次上料 " + reelQty;
        }

        BaseMaterialBatch batch = null;
        if (req.getMaterialBatch() != null && !req.getMaterialBatch().isBlank()) {
            batch = batchMapper.selectOne(new LambdaQueryWrapper<BaseMaterialBatch>()
                    .eq(BaseMaterialBatch::getBatchNo, req.getMaterialBatch()));
            if (batch == null) {
                resp.put("batchWarning", "批次 " + req.getMaterialBatch() + " 未在系统中登记，请通知库管补录");
            }
        }

        ProdMaterialRecord record = new ProdMaterialRecord();
        record.setWoNo(wo.getWoNo());
        record.setSn(req.getSn());
        record.setMaterialCode(req.getMaterialCode());
        record.setMaterialName(material == null ? null : material.getMaterialName());
        record.setMaterialBatch(req.getMaterialBatch());
        record.setReelQty(reelQty);
        record.setUsedQty(BigDecimal.ZERO);
        record.setSlotNo(req.getSlotNo());
        record.setDeviceCode(req.getDeviceCode());
        record.setProcessCode(req.getProcessCode() != null ? req.getProcessCode()
                : (bom == null ? null : bom.getProcessCode()));
        record.setOperator(UserContext.operator());
        record.setFeedTime(LocalDateTime.now());
        record.setCheckResult(blockReason == null ? MesConst.Result.MATCH : MesConst.Result.BLOCK);
        record.setCheckMsg(blockReason);
        record.setRemark(req.getRemark());
        recordMapper.insert(record);

        if (blockReason != null) {
            alarmService.raise(MesConst.Alarm.TYPE_MATERIAL_BLOCK, MesConst.Alarm.LEVEL_HIGH,
                    "上料防错拦截", blockReason + "（工单 " + wo.getWoNo() + "，操作人 " + UserContext.operator() + "）",
                    "WORK_ORDER", wo.getWoNo(), MesConst.Role.TEAM_LEADER);
            resp.put("result", MesConst.Result.BLOCK);
            resp.put("message", "🛑 防错拦截：" + blockReason);
            resp.put("checkMsg", blockReason);
            return resp;
        }

        // 扣减库存并登记批次
        material.setStockQty(material.getStockQty() == null
                ? BigDecimal.ZERO : material.getStockQty().subtract(reelQty));
        materialMapper.updateById(material);
        if (batch == null && req.getMaterialBatch() != null && !req.getMaterialBatch().isBlank()) {
            BaseMaterialBatch newBatch = new BaseMaterialBatch();
            newBatch.setBatchNo(req.getMaterialBatch());
            newBatch.setMaterialCode(req.getMaterialCode());
            newBatch.setMaterialName(material.getMaterialName());
            newBatch.setQty(reelQty);
            newBatch.setSupplier(material.getSupplier());
            newBatch.setReceiveTime(LocalDateTime.now());
            newBatch.setStatus(1);
            batchMapper.insert(newBatch);
        }

        resp.put("result", MesConst.Result.MATCH);
        resp.put("message", "上料校验通过：物料与工单 BOM 一致");
        resp.put("slotExpect", bom == null ? null : bom.getSlotDesc());
        resp.put("stockAfter", material.getStockQty());
        return resp;
    }

    /** 入库（含批次登记） */
    @Transactional
    public BaseMaterialBatch stockIn(String materialCode, String batchNo, BigDecimal qty, String supplier) {
        BaseMaterial material = materialMapper.selectOne(new LambdaQueryWrapper<BaseMaterial>()
                .eq(BaseMaterial::getMaterialCode, materialCode));
        if (material == null) {
            throw new BizException(404, "物料不存在: " + materialCode);
        }
        BaseMaterialBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<BaseMaterialBatch>()
                .eq(BaseMaterialBatch::getBatchNo, batchNo));
        if (batch == null) {
            batch = new BaseMaterialBatch();
            batch.setBatchNo(batchNo);
            batch.setMaterialCode(materialCode);
            batch.setMaterialName(material.getMaterialName());
            batch.setQty(qty);
            batch.setSupplier(supplier == null ? material.getSupplier() : supplier);
            batch.setReceiveTime(LocalDateTime.now());
            batch.setExpireTime(LocalDateTime.now().plusMonths(6));
            batch.setStatus(1);
            batchMapper.insert(batch);
        } else {
            batch.setQty((batch.getQty() == null ? BigDecimal.ZERO : batch.getQty()).add(qty));
            batchMapper.updateById(batch);
        }
        material.setStockQty((material.getStockQty() == null ? BigDecimal.ZERO : material.getStockQty()).add(qty));
        materialMapper.updateById(material);
        return batch;
    }

    public Page<ProdMaterialRecord> records(long pageNum, long pageSize, String woNo, String result) {
        return recordMapper.selectPage(new Page<>(pageNum, pageSize), new LambdaQueryWrapper<ProdMaterialRecord>()
                .eq(woNo != null && !woNo.isBlank(), ProdMaterialRecord::getWoNo, woNo)
                .eq(result != null && !result.isBlank(), ProdMaterialRecord::getCheckResult, result)
                .orderByDesc(ProdMaterialRecord::getFeedTime));
    }

    /** 工单用料清单（追溯、成本统计用） */
    public List<Map<String, Object>> consumptionOf(String woNo) {
        List<ProdMaterialRecord> records = recordMapper.selectList(new LambdaQueryWrapper<ProdMaterialRecord>()
                .eq(ProdMaterialRecord::getWoNo, woNo)
                .eq(ProdMaterialRecord::getCheckResult, MesConst.Result.MATCH));
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (ProdMaterialRecord r : records) {
            Map<String, Object> item = grouped.computeIfAbsent(r.getMaterialCode(), k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("materialCode", r.getMaterialCode());
                m.put("materialName", r.getMaterialName());
                m.put("batches", new ArrayList<String>());
                m.put("qty", BigDecimal.ZERO);
                return m;
            });
            item.put("qty", ((BigDecimal) item.get("qty")).add(
                    r.getReelQty() == null ? BigDecimal.ZERO : r.getReelQty()));
            if (r.getMaterialBatch() != null) {
                @SuppressWarnings("unchecked")
                List<String> batches = (List<String>) item.get("batches");
                if (!batches.contains(r.getMaterialBatch())) {
                    batches.add(r.getMaterialBatch());
                }
            }
        }
        return new ArrayList<>(grouped.values());
    }

    /** 低于安全库存预警清单 */
    public List<BaseMaterial> shortageList() {
        List<BaseMaterial> materials = materialMapper.selectList(new LambdaQueryWrapper<>());
        List<BaseMaterial> result = new ArrayList<>();
        for (BaseMaterial m : materials) {
            BigDecimal stock = m.getStockQty() == null ? BigDecimal.ZERO : m.getStockQty();
            BigDecimal safe = m.getSafetyStock() == null ? BigDecimal.ZERO : m.getSafetyStock();
            if (safe.compareTo(BigDecimal.ZERO) > 0 && stock.compareTo(safe) < 0) {
                result.add(m);
            }
        }
        return result;
    }
}
