package com.qtech.mes.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.BaseSpcParam;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.QcSpcData;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.BaseSpcParamMapper;
import com.qtech.mes.mapper.ProdWipMapper;
import com.qtech.mes.service.QcService;
import com.qtech.mes.init.DataSeeder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

/**
 * 设备数据模拟接口。
 *
 * 说明：真实产线上这里对接贴片机/焊线机/AA 设备的 PLC 或设备软件接口，
 * 前期没有硬件条件时，用本接口模拟设备上报（第二、三阶段可无痛替换为真实采集）。
 */
@RestController
@RequestMapping("/api/mock")
@RequiredArgsConstructor
public class MockController {

    private final BaseSpcParamMapper spcParamMapper;
    private final BaseDeviceMapper deviceMapper;
    private final ProdWipMapper wipMapper;
    private final QcService qcService;
    private final DataSeeder dataSeeder;
    private final DataSource dataSource;
    private final Random random = new Random();

    /**
     * 模拟设备连续上报 SPC 数据（例如焊线机每焊一颗上传一次拉力值）。
     */
    @PostMapping("/device-data")
    public R<Map<String, Object>> deviceData(@RequestParam(required = false) String paramCode,
                                             @RequestParam(defaultValue = "20") int rounds,
                                             @RequestParam(defaultValue = "0.06") double noise) {
        List<BaseSpcParam> params = spcParamMapper.selectList(new LambdaQueryWrapper<BaseSpcParam>()
                .eq(paramCode != null && !paramCode.isBlank(), BaseSpcParam::getParamCode, paramCode));
        if (params.isEmpty()) {
            return R.fail("没有可模拟的 SPC 参数");
        }
        // 取一个在制产品的二维码，让模拟数据挂在真实产品上
        ProdWip wip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>()
                .in(ProdWip::getStatus, "WAITING", "PROCESSING")
                .last("limit 1"));

        int created = 0;
        List<Map<String, Object>> samples = new ArrayList<>();
        for (BaseSpcParam param : params) {
            BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                    .eq(param.getDeviceType() != null, BaseDevice::getDeviceType, param.getDeviceType())
                    .last("limit 1"));
            double target = param.getTargetValue() == null ? 0 : param.getTargetValue().doubleValue();
            double sd = Math.abs(target) * noise;
            for (int i = 0; i < rounds; i++) {
                // 5% 概率制造一个异常点，用于演示管制图判异告警
                double value = target + random.nextGaussian() * sd;
                if (random.nextDouble() < 0.05) {
                    double usl = param.getUsl() == null ? target * 1.2 : param.getUsl().doubleValue();
                    value = usl + Math.abs(random.nextGaussian() * sd);
                }
                QcSpcData data = new QcSpcData();
                data.setWoNo(wip == null ? null : wip.getWoNo());
                data.setSn(wip == null ? null : wip.getSn());
                data.setProcessCode(param.getProcessCode());
                data.setDeviceCode(device == null ? null : device.getDeviceCode());
                data.setParamCode(param.getParamCode());
                data.setParamName(param.getParamName());
                data.setParamValue(BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP));
                data.setTargetValue(param.getTargetValue());
                data.setUsl(param.getUsl());
                data.setLsl(param.getLsl());
                data.setDataSource("DEVICE");
                data.setSampleTime(LocalDateTime.now().minusSeconds((long) (rounds - i) * 30));
                data.setOperator("设备采集");
                qcService.addSpcData(data);
                created++;
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("paramCode", param.getParamCode());
                s.put("paramName", param.getParamName());
                s.put("value", data.getParamValue());
                s.put("unit", param.getUnit());
                samples.add(s);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", created);
        result.put("samples", samples);
        result.put("message", "已模拟 " + created + " 条设备上报数据");
        return R.ok(result);
    }

    /**
     * 一键重置演示数据（仅 H2 演示环境可用）：
     * 清空全部表 → 重建表结构 → 重新灌入演示数据。适合演示 / 答辩前恢复初始状态。
     */
    @PostMapping("/reset-demo")
    public R<Map<String, Object>> resetDemo() {
        try (Connection conn = dataSource.getConnection()) {
            if (!conn.getMetaData().getDatabaseProductName().toLowerCase().contains("h2")) {
                return R.fail(400, "当前使用的是 MySQL 数据库，出于安全考虑不支持一键重置，请手工执行 SQL");
            }
            try (Statement st = conn.createStatement()) {
                st.execute("DROP ALL OBJECTS");
            }
            ScriptUtils.executeSqlScript(conn, new ClassPathResource("db/schema-h2.sql"));
        } catch (Exception e) {
            return R.fail("重置失败：" + e.getMessage());
        }
        dataSeeder.run(null);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", "演示数据已重置，请重新登录");
        return R.ok(result);
    }
}
