package com.qtech.mes.controller;

import com.qtech.mes.common.MesConst;
import com.qtech.mes.common.PageResult;
import com.qtech.mes.common.R;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.entity.QcInspect;
import com.qtech.mes.entity.QcSpcData;
import com.qtech.mes.security.RequireRoles;
import com.qtech.mes.service.QcService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 品质管理接口：检测、不良闭环、SPC、柏拉图 */
@RestController
@RequestMapping("/api/qc")
@RequiredArgsConstructor
public class QcController {

    private final QcService qcService;

    // -------------------------------------------------------------- 检测 --

    @PostMapping("/inspect")
    @RequireRoles({MesConst.Role.QC, MesConst.Role.OPERATOR})
    public R<QcInspect> inspect(@RequestBody QcInspect inspect) {
        return R.ok("检测记录已保存", qcService.inspect(inspect));
    }

    @GetMapping("/inspect/page")
    public R<PageResult<QcInspect>> inspectPage(@RequestParam(defaultValue = "1") long pageNum,
                                                @RequestParam(defaultValue = "10") long pageSize,
                                                @RequestParam(required = false) String type,
                                                @RequestParam(required = false) String result) {
        return R.ok(PageResult.of(qcService.inspectPage(pageNum, pageSize, type, result)));
    }

    // -------------------------------------------------------------- 不良 --

    @PostMapping("/defect")
    @RequireRoles({MesConst.Role.QC, MesConst.Role.OPERATOR})
    public R<QcDefect> saveDefect(@RequestBody QcDefect defect) {
        return R.ok("不良已登记", qcService.saveDefect(defect));
    }

    @GetMapping("/defect/page")
    public R<PageResult<QcDefect>> defectPage(@RequestParam(defaultValue = "1") long pageNum,
                                              @RequestParam(defaultValue = "10") long pageSize,
                                              @RequestParam(required = false) String status,
                                              @RequestParam(required = false) String woNo) {
        return R.ok(PageResult.of(qcService.defectPage(pageNum, pageSize, status, woNo)));
    }

    @GetMapping("/defect/{id}")
    public R<QcDefect> defect(@PathVariable Long id) {
        return R.ok(qcService.defectById(id));
    }

    /** 不良处置：返修 / 报废 / 让步接收 */
    @PostMapping("/defect/{id}/handle")
    @RequireRoles({MesConst.Role.QC})
    public R<QcDefect> handle(@PathVariable Long id, @RequestBody HandleBody body) {
        return R.ok("处置完成", qcService.handleDefect(id, body.getHandleType(), body.getRemark()));
    }

    /** 5Why 根因分析 */
    @PostMapping("/defect/{id}/five-why")
    @RequireRoles({MesConst.Role.QC, MesConst.Role.TEAM_LEADER})
    public R<QcDefect> fiveWhy(@PathVariable Long id, @RequestBody QcDefect body) {
        return R.ok("根因分析已保存", qcService.fiveWhy(id, body));
    }

    /** 改善效果验证并闭环 */
    @PostMapping("/defect/{id}/verify")
    @RequireRoles({MesConst.Role.QC})
    public R<QcDefect> verify(@PathVariable Long id, @RequestBody VerifyBody body) {
        return R.ok("已闭环", qcService.verify(id, body.getVerifyResult()));
    }

    @Data
    public static class HandleBody {
        private String handleType;
        private String remark;
    }

    @Data
    public static class VerifyBody {
        private String verifyResult;
    }

    // --------------------------------------------------------------- SPC --

    @PostMapping("/spc")
    @RequireRoles({MesConst.Role.QC, MesConst.Role.OPERATOR, MesConst.Role.EQUIPMENT_ENGINEER})
    public R<QcSpcData> addSpc(@RequestBody QcSpcData data) {
        return R.ok("SPC 数据已录入", qcService.addSpcData(data));
    }

    @GetMapping("/spc/chart")
    public R<Map<String, Object>> chart(@RequestParam String paramCode,
                                        @RequestParam(defaultValue = "30") int limit) {
        return R.ok(qcService.controlChart(paramCode, limit));
    }

    @GetMapping("/spc/page")
    public R<PageResult<QcSpcData>> spcPage(@RequestParam(defaultValue = "1") long pageNum,
                                            @RequestParam(defaultValue = "10") long pageSize,
                                            @RequestParam(required = false) String paramCode) {
        return R.ok(PageResult.of(qcService.spcPage(pageNum, pageSize, paramCode)));
    }

    @GetMapping("/pareto")
    public R<Map<String, Object>> pareto(@RequestParam(defaultValue = "7") int days,
                                         @RequestParam(required = false) String woNo) {
        return R.ok(qcService.pareto(days, woNo));
    }

    @GetMapping("/defect-by-process")
    public R<List<Map<String, Object>>> defectByProcess(@RequestParam(defaultValue = "7") int days) {
        return R.ok(qcService.defectByProcess(days));
    }
}
