package com.qtech.mes.init;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.MesConst;
import com.qtech.mes.dto.LineChangeRequest;
import com.qtech.mes.dto.MaterialFeedRequest;
import com.qtech.mes.entity.BaseBom;
import com.qtech.mes.entity.BaseDefect;
import com.qtech.mes.entity.BaseDevice;
import com.qtech.mes.entity.BaseMaterial;
import com.qtech.mes.entity.BaseProcess;
import com.qtech.mes.entity.BaseProduct;
import com.qtech.mes.entity.BaseProductRoute;
import com.qtech.mes.entity.BaseSpcParam;
import com.qtech.mes.entity.DeviceCheck;
import com.qtech.mes.entity.DeviceFault;
import com.qtech.mes.entity.DeviceMaintain;
import com.qtech.mes.entity.DeviceOee;
import com.qtech.mes.entity.FivesIssue;
import com.qtech.mes.entity.ProdReport;
import com.qtech.mes.entity.ProdWip;
import com.qtech.mes.entity.ProdWipLog;
import com.qtech.mes.entity.ProdWorkOrder;
import com.qtech.mes.entity.QcDefect;
import com.qtech.mes.entity.QcInspect;
import com.qtech.mes.entity.QcSpcData;
import com.qtech.mes.entity.SysRole;
import com.qtech.mes.entity.SysUser;
import com.qtech.mes.mapper.BaseBomMapper;
import com.qtech.mes.mapper.BaseDefectMapper;
import com.qtech.mes.mapper.BaseDeviceMapper;
import com.qtech.mes.mapper.BaseMaterialMapper;
import com.qtech.mes.mapper.BaseProcessMapper;
import com.qtech.mes.mapper.BaseProductMapper;
import com.qtech.mes.mapper.BaseProductRouteMapper;
import com.qtech.mes.mapper.BaseSpcParamMapper;
import com.qtech.mes.mapper.DeviceCheckMapper;
import com.qtech.mes.mapper.DeviceFaultMapper;
import com.qtech.mes.mapper.DeviceMaintainMapper;
import com.qtech.mes.mapper.DeviceOeeMapper;
import com.qtech.mes.mapper.FivesIssueMapper;
import com.qtech.mes.mapper.ProdReportMapper;
import com.qtech.mes.mapper.ProdWipLogMapper;
import com.qtech.mes.mapper.ProdWipMapper;
import com.qtech.mes.mapper.ProdWorkOrderMapper;
import com.qtech.mes.mapper.QcDefectMapper;
import com.qtech.mes.mapper.QcInspectMapper;
import com.qtech.mes.mapper.QcSpcDataMapper;
import com.qtech.mes.mapper.SysRoleMapper;
import com.qtech.mes.mapper.SysUserMapper;
import com.qtech.mes.mapper.SysAiProviderMapper;
import com.qtech.mes.security.LoginUser;
import com.qtech.mes.security.UserContext;
import com.qtech.mes.service.AlarmService;
import com.qtech.mes.service.AuthService;
import com.qtech.mes.service.DeviceService;
import com.qtech.mes.service.MaterialService;
import com.qtech.mes.service.WorkOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 演示数据初始化：首次启动时灌入一套贴合 COB/SMT 摄像头模组产线的业务数据，
 * 让首页看板、追溯、SPC 管制图、柏拉图、OEE、5S 报表一打开就有内容可看。
 *
 * 已存在数据时自动跳过，不会覆盖使用中录入的数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    private static final DateTimeFormatter YYYYMMDD = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter MMdd = DateTimeFormatter.ofPattern("MMdd");

    private final SysRoleMapper roleMapper;
    private final SysUserMapper userMapper;
    private final SysAiProviderMapper aiProviderMapper;
    private final BaseProcessMapper processMapper;
    private final BaseProductMapper productMapper;
    private final BaseMaterialMapper materialMapper;
    private final BaseBomMapper bomMapper;
    private final BaseProductRouteMapper routeMapper;
    private final BaseDeviceMapper deviceMapper;
    private final BaseDefectMapper defectTypeMapper;
    private final BaseSpcParamMapper spcParamMapper;
    private final ProdWorkOrderMapper workOrderMapper;
    private final ProdWipMapper wipMapper;
    private final ProdWipLogMapper wipLogMapper;
    private final ProdReportMapper reportMapper;
    private final QcInspectMapper inspectMapper;
    private final QcDefectMapper defectMapper;
    private final QcSpcDataMapper spcMapper;
    private final DeviceCheckMapper checkMapper;
    private final DeviceMaintainMapper maintainMapper;
    private final DeviceFaultMapper faultMapper;
    private final DeviceOeeMapper oeeMapper;
    private final FivesIssueMapper issueMapper;
    private final WorkOrderService workOrderService;
    private final MaterialService materialService;
    private final DeviceService deviceService;
    private final AlarmService alarmService;

    private final Random random = new Random(20260925L);

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        upgradeProcessTerms();
        if (userMapper.selectCount(null) > 0) {
            // 升级场景：原有数据保留，只补齐缺失的 AI 模型配置
            if (aiProviderMapper.selectCount(null) == 0) {
                log.info("检测到 AI 模型配置缺失，补充初始化 ...");
                seedAiProviders();
                log.info("AI 模型配置初始化完成（密钥请在助手设置里自行填写）");
            }
            log.info("数据库中已存在数据，跳过演示数据初始化");
            return;
        }
        log.info("首次启动：开始初始化基础数据与演示业务数据 ...");
        UserContext.set(adminUser());
        try {
            seedRolesAndUsers();
            seedProcesses();
            seedProductsAndBom();
            seedRoutes();
            seedDevices();
            seedDefectTypes();
            seedSpcParams();
            seedAiProviders();
            seedBusinessData();
            seedHealthScenario(LocalDate.now());
        } finally {
            UserContext.clear();
        }
        log.info("演示数据初始化完成，登录账号 admin / 123456");
    }

    private LoginUser adminUser() {
        return new LoginUser(1L, "admin", "张工", MesConst.Role.ADMIN);
    }

    private void actAs(String realName, String role) {
        UserContext.set(new LoginUser(9L, "seed", realName, role));
    }

    // ------------------------------------------------------------ 角色与用户 --

    private void seedRolesAndUsers() {
        role(MesConst.Role.ADMIN, "系统管理员", "账号、角色权限、基础数据维护、全部业务");
        role(MesConst.Role.TEAM_LEADER, "班组长", "工单管理、换线校验、5S 审核、产线看板");
        role(MesConst.Role.OPERATOR, "产线操作员", "扫码过站、上料扫码、点检填报、问题上报");
        role(MesConst.Role.QC, "QC质检", "检测录入、不良判定、SPC 监控、问题闭环");
        role(MesConst.Role.EQUIPMENT_ENGINEER, "设备工程师", "设备保养、故障处理、OEE 分析");
        user("admin", "张工", MesConst.Role.ADMIN, "信息部", "DEMO-0001");
        user("lead01", "李班长", MesConst.Role.TEAM_LEADER, "COB车间", "DEMO-0002");
        user("op01", "王小丽", MesConst.Role.OPERATOR, "COB车间", "DEMO-0003");
        user("op02", "陈明", MesConst.Role.OPERATOR, "COB车间", "DEMO-0004");
        user("qc01", "刘质检", MesConst.Role.QC, "品质部", "DEMO-0005");
        user("eq01", "赵工", MesConst.Role.EQUIPMENT_ENGINEER, "设备部", "DEMO-0006");
    }

    private void role(String code, String name, String desc) {
        SysRole r = new SysRole();
        r.setRoleCode(code);
        r.setRoleName(name);
        r.setDescription(desc);
        r.setMenus("all");
        r.setCreateTime(LocalDateTime.now());
        roleMapper.insert(r);
    }

    private void user(String username, String realName, String roleCode, String dept, String phone) {
        SysUser u = new SysUser();
        u.setUsername(username);
        u.setPassword(AuthService.Pwd.encode("123456"));
        u.setRealName(realName);
        u.setRoleCode(roleCode);
        u.setDept(dept);
        u.setPhone(phone);
        u.setStatus(1);
        u.setCreateTime(LocalDateTime.now());
        u.setUpdateTime(LocalDateTime.now());
        userMapper.insert(u);
    }

    // ---------------------------------------------------------------- 工序 --

    private void seedProcesses() {
        proc("PCB_MARK", "PCB激光打标", 1, "SMT", 20, "SMT_MARK", 0, 0, null,
                "为每块 PCB 打上唯一二维码，实现单体级追溯");
        proc("BAKE", "烘烤去潮", 2, "SMT", 120, "BAKE", 0, 1, null,
                "去除 PCB 受潮水分，保障印刷与焊接质量");
        proc("PRINT", "锡膏印刷", 3, "SMT", 40, "SMT_PRINT", 0, 1, null, "钢网印刷锡膏到焊盘");
        proc("SPI", "SPI锡膏检测", 4, "SMT", 25, "SPI", 1, 1, null,
                "检测锡膏偏移、少锡、多锡、短路、拉尖、面积/体积/高度");
        proc("MOUNT", "贴片", 5, "SMT", 60, "SMT_MOUNT", 0, 1, null, "富士/松下贴片机贴装元件");
        proc("AOI", "AOI光学检测", 6, "SMT", 30, "AOI", 1, 1, null, "检测偏移、翘件、极性反、缺件");
        proc("XRAY", "X-Ray焊点检测", 7, "SMT", 45, "XRAY", 1, 1, null,
                "X-Ray 透视检测 BGA 等底部不可见焊点的空焊、少锡、短路");
        proc("PLASMA", "等离子清洗", 8, "COB", 300, "PLASMA", 0, 1, 240,
                "清洗并活化表面；清洗后须 4 小时内流转（时效管控）");
        proc("WIRE_BOND", "焊线（BSOB）", 9, "COB", 90, "WIRE_BOND", 0, 1, null,
                "金线球-线-球焊接，拉力要求 ≥6gf");
        proc("DISPENSE", "精密点胶", 10, "COB", 45, "DISPENSE", 0, 1, 60,
                "点胶后 1 小时内完成固化衔接");
        proc("AA", "AA主动对准", 11, "AA", 150, "AA", 0, 1, null,
                "六自由度主动对准；0.8 视场 CPS 调优，光学中心误差 ≤±3 像素（约 2.4μm）");
        proc("UV", "UV固化", 12, "AA", 30, "UV", 0, 1, null, "UV 灯照射固化胶水");
        proc("FINAL_QA", "终检", 13, "TEST", 60, "TEST", 1, 1, null, "外观、成像/功能与尺寸终检");
        proc("PACK", "包装入库", 14, "PACK", 30, "PACK", 0, 1, null, "载带包装、贴标入库");
    }

    /** 把旧演示库中的工序名称/说明升级到与培训纪要一致的口径（幂等，仅替换旧值）。 */
    private void upgradeProcessTerms() {
        upgradeProcess("SPI", "SPI锡膏检测", "SPI锡膏检测",
                "检测锡膏偏移、少锡、多锡、短路、体积、高度",
                "检测锡膏偏移、少锡、多锡、短路、拉尖、面积/体积/高度");
        upgradeProcess("XRAY", "X-Ray检测(SV)", "X-Ray焊点检测",
                "透视检测 BGA 等底部焊点的空焊、少锡、短路",
                "X-Ray 透视检测 BGA 等底部不可见焊点的空焊、少锡、短路");
        upgradeProcess("WIRE_BOND", "焊线(BSOB)", "焊线（BSOB）", null, null);
        upgradeProcess("AA", "AA主动对准", "AA主动对准",
                "六自由度主动对准，光学中心误差 ≤±3 像素",
                "六自由度主动对准；0.8 视场 CPS 调优，光学中心误差 ≤±3 像素（约 2.4μm）");
        upgradeProcess("FINAL_QA", "终检", "终检",
                "外观、成像、尺寸终检", "外观、成像/功能与尺寸终检");
    }

    private void upgradeProcess(String code, String oldName, String newName, String oldDesc, String newDesc) {
        BaseProcess p = processMapper.selectOne(new LambdaQueryWrapper<BaseProcess>()
                .eq(BaseProcess::getProcessCode, code).last("limit 1"));
        if (p == null) {
            return;
        }
        boolean changed = false;
        if (oldName.equals(p.getProcessName()) && newName != null && !newName.equals(p.getProcessName())) {
            p.setProcessName(newName);
            changed = true;
        }
        if (oldDesc != null && oldDesc.equals(p.getDescription()) && newDesc != null) {
            p.setDescription(newDesc);
            changed = true;
        }
        if (changed) {
            processMapper.updateById(p);
        }
    }

    private void proc(String code, String name, int seq, String stage, int cycle, String deviceType,
                      int needInspect, int needDevice, Integer timeLimit, String desc) {
        BaseProcess p = new BaseProcess();
        p.setProcessCode(code);
        p.setProcessName(name);
        p.setSeqNo(seq);
        p.setStage(stage);
        p.setStdCycleTime(BigDecimal.valueOf(cycle));
        p.setDeviceType(deviceType);
        p.setNeedInspect(needInspect);
        p.setNeedDevice(needDevice);
        p.setTimeLimitMin(timeLimit);
        p.setDescription(desc);
        processMapper.insert(p);
    }

    // ------------------------------------------------------------ 产品与物料 --

    private void seedProductsAndBom() {
        product("CAM-2M-01", "200万像素摄像头模组(屏下指纹版)", "QT-2M-CSP", "2MP", "B",
                "支持屏下指纹与面部识别，COB 封装标准产品");
        product("CAM-8M-01", "800万像素摄像头模组", "QT-8M-COB", "8MP", "B", "中端手机主摄模组");
        product("CAM-13M-AA-01", "1300万像素大光圈AA模组", "QT-13M-AA", "13MP", "A",
                "大光圈高像素，采用 AA 主动对准制程的 A 类技术等级产品");

        material("PCB-FPC-2M-001", "软硬结合板FPC", "2层 0.3mm 沉金", "EA", "PCBA", "深南电路",
                8000, 2000, "12个月");
        material("CIS-2M-001", "200万像素CMOS图像传感器", "1/5英寸 CSP 封装", "EA", "SENSOR",
                "豪威科技", 8000, 2000, "24个月");
        material("SOLDER-PASTE-01", "无铅锡膏", "SAC305 Type4", "KG", "SOLDER", "千住金属",
                50, 10, "6个月");
        material("CAP-0402-104", "贴片电容", "0402 100nF X7R", "EA", "ELECTRONIC", "国巨电子",
                60000, 10000, "24个月");
        material("RES-0402-103", "贴片电阻", "0402 10K 1%", "EA", "ELECTRONIC", "国巨电子",
                40000, 8000, "24个月");
        material("GOLD-WIRE-08", "金线", "0.8mil 99.99% 四九金", "KG", "WIRE", "田中贵金属",
                6, 2, "24个月");
        material("UV-GLUE-001", "UV固化胶", "UV-3380 折射率1.52", "KG", "ADHESIVE", "德邦电子",
                20, 5, "8个月");
        material("LENS-2M-F20", "200万像素大光圈镜头", "F2.0 视场角78度", "EA", "LENS", "舜宇光学",
                8000, 2000, "12个月");
        material("IR-FILTER-2M", "IR滤光片", "650nm 蓝玻璃", "EA", "LENS", "水晶光电",
                8000, 2000, "12个月");
        material("VCM-AF-01", "VCM自动对焦马达", "AF 6mm 行程", "EA", "VCM", "TDK-EPC",
                8000, 2000, "12个月");
        material("TAPE-CARRIER-01", "载带包装材料", "8mm 载带+盖带", "EA", "PACKAGING", "长盈精密",
                20000, 5000, "24个月");
        material("CIS-8M-001", "800万像素CMOS图像传感器", "1/4英寸 8MP", "EA", "SENSOR", "索尼半导体",
                5000, 1000, "24个月");
        material("LENS-8M-F18", "800万像素镜头", "F1.8 视场角76度", "EA", "LENS", "舜宇光学",
                5000, 1000, "12个月");
        material("IR-FILTER-8M", "IR滤光片", "8M 规格蓝玻璃", "EA", "LENS", "水晶光电",
                5000, 1000, "12个月");
        material("CIS-13M-001", "1300万像素CMOS图像传感器", "1/3英寸 13MP", "EA", "SENSOR", "索尼半导体",
                4000, 800, "24个月");
        material("LENS-13M-F16", "1300万像素大光圈镜头", "F1.6 视场角80度", "EA", "LENS", "舜宇光学",
                4000, 800, "12个月");
        material("VCM-AF-02", "VCM自动对焦马达(大行程)", "AF 8mm 行程", "EA", "VCM", "TDK-EPC",
                4000, 800, "12个月");

        // ---- 200万像素模组 BOM ----
        bom("CAM-2M-01", "PCB-FPC-2M-001", "软硬结合板FPC", 1, "EA", "MOUNT", "01");
        bom("CAM-2M-01", "SOLDER-PASTE-01", "无铅锡膏", 0.0005, "KG", "PRINT", "S1");
        bom("CAM-2M-01", "CAP-0402-104", "贴片电容", 4, "EA", "MOUNT", "02");
        bom("CAM-2M-01", "RES-0402-103", "贴片电阻", 2, "EA", "MOUNT", "03");
        bom("CAM-2M-01", "CIS-2M-001", "200万像素CMOS图像传感器", 1, "EA", "MOUNT", "04");
        bom("CAM-2M-01", "GOLD-WIRE-08", "金线", 0.0002, "KG", "WIRE_BOND", "W1");
        bom("CAM-2M-01", "UV-GLUE-001", "UV固化胶", 0.002, "KG", "DISPENSE", "G1");
        bom("CAM-2M-01", "LENS-2M-F20", "200万像素大光圈镜头", 1, "EA", "AA", "A1");
        bom("CAM-2M-01", "IR-FILTER-2M", "IR滤光片", 1, "EA", "AA", "A2");
        bom("CAM-2M-01", "VCM-AF-01", "VCM自动对焦马达", 1, "EA", "AA", "A3");
        bom("CAM-2M-01", "TAPE-CARRIER-01", "载带包装材料", 1, "EA", "PACK", "P1");

        // ---- 800万像素模组 BOM ----
        bom("CAM-8M-01", "PCB-FPC-2M-001", "软硬结合板FPC", 1, "EA", "MOUNT", "01");
        bom("CAM-8M-01", "SOLDER-PASTE-01", "无铅锡膏", 0.0005, "KG", "PRINT", "S1");
        bom("CAM-8M-01", "CIS-8M-001", "800万像素CMOS图像传感器", 1, "EA", "MOUNT", "04");
        bom("CAM-8M-01", "GOLD-WIRE-08", "金线", 0.00025, "KG", "WIRE_BOND", "W1");
        bom("CAM-8M-01", "UV-GLUE-001", "UV固化胶", 0.002, "KG", "DISPENSE", "G1");
        bom("CAM-8M-01", "LENS-8M-F18", "800万像素镜头", 1, "EA", "AA", "A1");
        bom("CAM-8M-01", "IR-FILTER-8M", "IR滤光片", 1, "EA", "AA", "A2");
        bom("CAM-8M-01", "TAPE-CARRIER-01", "载带包装材料", 1, "EA", "PACK", "P1");

        // ---- 1300万像素 AA 模组 BOM ----
        bom("CAM-13M-AA-01", "PCB-FPC-2M-001", "软硬结合板FPC", 1, "EA", "MOUNT", "01");
        bom("CAM-13M-AA-01", "SOLDER-PASTE-01", "无铅锡膏", 0.0006, "KG", "PRINT", "S1");
        bom("CAM-13M-AA-01", "CIS-13M-001", "1300万像素CMOS图像传感器", 1, "EA", "MOUNT", "04");
        bom("CAM-13M-AA-01", "GOLD-WIRE-08", "金线", 0.0003, "KG", "WIRE_BOND", "W1");
        bom("CAM-13M-AA-01", "UV-GLUE-001", "UV固化胶", 0.003, "KG", "DISPENSE", "G1");
        bom("CAM-13M-AA-01", "LENS-13M-F16", "1300万像素大光圈镜头", 1, "EA", "AA", "A1");
        bom("CAM-13M-AA-01", "IR-FILTER-8M", "IR滤光片", 1, "EA", "AA", "A2");
        bom("CAM-13M-AA-01", "VCM-AF-02", "VCM自动对焦马达(大行程)", 1, "EA", "AA", "A3");
        bom("CAM-13M-AA-01", "TAPE-CARRIER-01", "载带包装材料", 1, "EA", "PACK", "P1");
    }

    private void product(String code, String name, String model, String pixel, String level, String desc) {
        BaseProduct p = new BaseProduct();
        p.setProductCode(code);
        p.setProductName(name);
        p.setModel(model);
        p.setPixel(pixel);
        p.setTechLevel(level);
        p.setDescription(desc);
        p.setStatus(1);
        p.setCreateTime(LocalDateTime.now());
        productMapper.insert(p);
    }

    private void material(String code, String name, String spec, String unit, String type,
                          String supplier, double stock, double safety, String shelfLife) {
        BaseMaterial m = new BaseMaterial();
        m.setMaterialCode(code);
        m.setMaterialName(name);
        m.setSpec(spec);
        m.setUnit(unit);
        m.setMaterialType(type);
        m.setSupplier(supplier);
        m.setStockQty(BigDecimal.valueOf(stock));
        m.setSafetyStock(BigDecimal.valueOf(safety));
        m.setShelfLife(shelfLife);
        m.setStatus(1);
        m.setCreateTime(LocalDateTime.now());
        materialMapper.insert(m);
    }

    private void bom(String productCode, String materialCode, String name, double qty, String unit,
                     String processCode, String slot) {
        BaseBom b = new BaseBom();
        b.setProductCode(productCode);
        b.setMaterialCode(materialCode);
        b.setMaterialName(name);
        b.setQtyPer(BigDecimal.valueOf(qty));
        b.setUnit(unit);
        b.setProcessCode(processCode);
        b.setSlotDesc(slot);
        bomMapper.insert(b);
    }

    private void seedRoutes() {
        String[] full = {"PCB_MARK", "BAKE", "PRINT", "SPI", "MOUNT", "AOI", "XRAY",
                "PLASMA", "WIRE_BOND", "DISPENSE", "AA", "UV", "FINAL_QA", "PACK"};
        String[] noAa = {"PCB_MARK", "BAKE", "PRINT", "SPI", "MOUNT", "AOI", "XRAY",
                "PLASMA", "WIRE_BOND", "DISPENSE", "FINAL_QA", "PACK"};
        route("CAM-2M-01", full);
        route("CAM-13M-AA-01", full);
        route("CAM-8M-01", noAa);
    }

    private void route(String productCode, String[] processes) {
        int seq = 1;
        for (String processCode : processes) {
            BaseProductRoute r = new BaseProductRoute();
            r.setProductCode(productCode);
            r.setProcessCode(processCode);
            r.setSeqNo(seq++);
            routeMapper.insert(r);
        }
    }

    // ---------------------------------------------------------------- 设备 --

    private void seedDevices() {
        device("SMT-MARK-01", "PCB激光打标机", "SMT_MARK", "大族激光 YLP-20", "SMT-L1", 1, 90);
        device("SMT-BAKE-01", "高温烘烤柜", "BAKE", "精宏 DHG-9145A", "SMT-L1", 1, 90);
        device("SMT-PRINT-01", "全自动锡膏印刷机", "SMT_PRINT", "DEK Horizon 03iX", "SMT-L1", 1, 30);
        device("SMT-SPI-01", "SPI锡膏检测仪", "SPI", "CyberOptics SE500", "SMT-L1", 1, 60);
        device("SMT-MNT-01", "富士NXT三代贴片机", "SMT_MOUNT", "FUJI NXT III", "SMT-L1", 1, 30);
        device("SMT-MNT-02", "松下NPM贴片机", "SMT_MOUNT", "Panasonic NPM-W2", "SMT-L1", 1, 30);
        device("SMT-AOI-01", "AOI光学检测仪", "AOI", "矩子科技 JZ-AOI-3D", "SMT-L1", 1, 60);
        device("SMT-XRAY-01", "X-Ray检测仪", "XRAY", "日联科技 AX8200", "SMT-L1", 1, 60);
        device("COB-PLASMA-01", "等离子清洗机", "PLASMA", "Plasmatreat FG5001", "COB-L1", 1, 90);
        device("COB-WB-01", "自动焊线机(BSOB)", "WIRE_BOND", "ASM iHawk", "COB-L1", 1, 30);
        device("COB-DISP-01", "自动点胶机", "DISPENSE", "武藏 ML-808FX", "COB-L1", 1, 60);
        device("COB-AA-01", "AA主动对准设备", "AA", "ASM AA-6DOF-A", "COB-L1", 1, 30);
        device("COB-UV-01", "UV固化机", "UV", "复坦希 UV-2000", "COB-L1", 1, 90);
        device("COB-QA-01", "三次元/终检工位", "TEST", "海克斯康 GLOBAL S", "COB-L1", 1, 180);
        device("PKG-01", "自动载带包装机", "PACK", "自研包装机 PKG-01", "COB-L1", 1, 180);
    }

    private void device(String code, String name, String type, String model, String line,
                        int checkCycle, int maintainCycle) {
        BaseDevice d = new BaseDevice();
        d.setDeviceCode(code);
        d.setDeviceName(name);
        d.setDeviceType(type);
        d.setModel(model);
        d.setLineCode(line);
        d.setStation(name);
        d.setCheckCycleDays(checkCycle);
        d.setMaintainCycleDays(maintainCycle);
        d.setOwner("赵工");
        d.setStatus("RUNNING");
        d.setPurchaseDate(LocalDate.now().minusYears(2));
        deviceMapper.insert(d);
    }

    // ------------------------------------------------------------ 不良字典 --

    private void seedDefectTypes() {
        defect("SPI_OFFSET", "锡膏偏移", "SPI", "印刷缺陷", "MINOR", "锡膏印刷位置偏移超规格");
        defect("SPI_LACK", "少锡", "SPI", "印刷缺陷", "MAJOR", "锡膏量不足");
        defect("SPI_EXTRA", "多锡", "SPI", "印刷缺陷", "MAJOR", "锡膏量过多");
        defect("SPI_SHORT", "锡膏短路", "SPI", "印刷缺陷", "CRITICAL", "相邻焊盘锡膏桥连");
        defect("SPI_BALL", "锡珠", "SPI", "印刷缺陷", "MINOR", "存在游离锡珠");
        defect("MNT_OFFSET", "元件偏移", "MOUNT", "贴装缺陷", "MAJOR", "元件贴装位置偏移");
        defect("MNT_TOMBSTONE", "元件翘件(墓碑)", "MOUNT", "贴装缺陷", "MAJOR", "元件一端翘起");
        defect("MNT_POLARITY", "极性反", "MOUNT", "贴装缺陷", "CRITICAL", "有极性元件方向贴反");
        defect("MNT_MISSING", "缺件", "MOUNT", "贴装缺陷", "CRITICAL", "应贴元件缺失");
        defect("MNT_WRONG", "错料", "MOUNT", "贴装缺陷", "CRITICAL", "贴上非 BOM 内物料");
        defect("XRAY_VOID", "空焊", "XRAY", "焊接缺陷", "MAJOR", "焊点内部空洞");
        defect("XRAY_XSHORT", "X-Ray短路", "XRAY", "焊接缺陷", "CRITICAL", "底部焊点桥连");
        defect("WB_BREAK", "金线断裂", "WIRE_BOND", "焊线缺陷", "CRITICAL", "金线本体断裂");
        defect("WB_BALL_OFF", "金球脱落", "WIRE_BOND", "焊线缺陷", "CRITICAL", "首球与焊盘脱离");
        defect("WB_PULL_LOW", "拉力不足", "WIRE_BOND", "焊线缺陷", "MAJOR", "金线拉力低于 6gf");
        defect("WB_NECK", "颈部断裂", "WIRE_BOND", "焊线缺陷", "MAJOR", "金线颈部应力集中断裂");
        defect("PL_TIMEOUT", "清洗后超期流转", "PLASMA", "工艺时效", "MAJOR",
                "等离子清洗后超过 4 小时未流转");
        defect("PL_ANGLE", "水滴角超标", "PLASMA", "工艺缺陷", "MAJOR", "水滴角大于 20 度，活化不足");
        defect("GL_OVERFLOW", "溢胶", "DISPENSE", "点胶缺陷", "MAJOR", "胶水溢出到非目标区域");
        defect("GL_LACK", "缺胶", "DISPENSE", "点胶缺陷", "MAJOR", "胶量不足导致粘接不良");
        defect("GL_BUBBLE", "胶内气泡", "DISPENSE", "点胶缺陷", "MINOR", "固化后存在气泡");
        defect("AA_CPS", "CPS曲线不达标", "AA", "AA缺陷", "MAJOR", "四角对比度曲线偏差大");
        defect("AA_CENTER", "光学中心偏移", "AA", "AA缺陷", "CRITICAL", "光学中心偏差超过正负3像素");
        defect("AA_DIRTY", "镜面脏点", "AA", "AA缺陷", "MAJOR", "镜头或传感器表面存在脏点");
        defect("AA_FOCUS", "对焦不良", "AA", "AA缺陷", "MAJOR", "成像清晰度不足");
        defect("QA_SCRATCH", "表面划伤", "FINAL_QA", "外观缺陷", "MINOR", "外观划伤");
        defect("QA_CRUSH", "连接器压伤", "FINAL_QA", "外观缺陷", "MAJOR", "连接器受压变形");
        defect("QA_FOREIGN", "异物", "FINAL_QA", "外观缺陷", "MAJOR", "模组内部或表面存在异物");
        defect("QA_DIRTY", "脏污", "FINAL_QA", "外观缺陷", "MINOR", "表面脏污");
        defect("QA_BLACK", "黑点", "FINAL_QA", "成像缺陷", "CRITICAL", "成像出现黑点");
    }

    private void defect(String code, String name, String processCode, String category,
                        String level, String desc) {
        BaseDefect d = new BaseDefect();
        d.setDefectCode(code);
        d.setDefectName(name);
        d.setProcessCode(processCode);
        d.setCategory(category);
        d.setLevel(level);
        d.setDescription(desc);
        defectTypeMapper.insert(d);
    }

    // ------------------------------------------------------------ SPC 参数 --

    /** AI 助手可选的模型服务（密钥留空，由管理员在助手设置里自行配置） */
    private void seedAiProviders() {
        aiProvider("local", "本地知识问答（内置，无需密钥）", "系统内置",
                "-", "/chat/completions", null,
                "builtin", "builtin", 1, 0, 1, 1, 1,
                "完全离线可用：内置系统操作手册与产线工艺知识库，配合系统数据查询直接作答");
        aiProvider("dashscope", "通义千问 Qwen（阿里云百炼）", "阿里云",
                "https://dashscope.aliyuncs.com/compatible-mode/v1", "/chat/completions", null,
                "qwen-plus,qwen-turbo,qwen-max,deepseek-v3,deepseek-r1", "qwen-plus", 1, 1, 0, 1, 10,
                "新用户有免费额度；同一密钥还能调用百炼上的 DeepSeek 模型");
        aiProvider("huaweicloud", "华为云 MaaS（盘古 / DeepSeek）", "华为云",
                "https://api.modelarts-maas.com/openai/v1", "/chat/completions", null,
                "pangu-chat", "pangu-chat", 1, 1, 0, 1, 15,
                "华为云 ModelArts 在线推理（MaaS），OpenAI 兼容；仅\"西南-贵阳一\"区域提供，"
                        + "新用户按模型有免费 Token 额度。模型名以控制台\"模型广场\"在架清单为准，可在设置里改");
        aiProvider("deepseek", "DeepSeek 官方", "深度求索",
                "https://api.deepseek.com", "/chat/completions", null,
                "deepseek-chat,deepseek-reasoner", "deepseek-chat", 0, 1, 0, 1, 20,
                "deepseek-chat 为 V3 通用模型，deepseek-reasoner 为 R1 推理模型（适合复杂分析）");
        aiProvider("siliconflow", "硅基流动 SiliconFlow", "硅基流动",
                "https://api.siliconflow.cn/v1", "/chat/completions", null,
                "deepseek-ai/DeepSeek-V3,Qwen/Qwen2.5-7B-Instruct,deepseek-ai/DeepSeek-R1", 
                "deepseek-ai/DeepSeek-V3", 1, 1, 0, 1, 30,
                "部分模型提供免费额度，注册即可试用；同样提供 DeepSeek 系列");
        aiProvider("zhipu", "智谱 GLM", "智谱AI",
                "https://open.bigmodel.cn/api/paas/v4", "/chat/completions", null,
                "glm-4-flash,glm-4-air,glm-4-plus", "glm-4-flash", 1, 1, 0, 1, 40,
                "glm-4-flash 为免费模型，适合日常问答");
        aiProvider("moonshot", "月之暗面 Kimi", "月之暗面",
                "https://api.moonshot.cn/v1", "/chat/completions", null,
                "moonshot-v1-8k,moonshot-v1-32k,kimi-latest", "moonshot-v1-8k", 0, 1, 0, 1, 50,
                "长文本能力强，适合阅读规范文档类问题");
        aiProvider("ollama", "本地 Ollama（完全免费）", "本地部署",
                "http://localhost:11434/v1", "/chat/completions", null,
                "qwen2.5:7b,deepseek-r1:7b,llama3.1:8b", "qwen2.5:7b", 1, 0, 0, 1, 60,
                "需在本机安装 Ollama 并 pull 模型；数据不出内网，适合正式产线环境");
        aiProvider("custom", "自定义（任意 OpenAI 兼容服务）", "自定义",
                "https://your-endpoint/v1", "/chat/completions", null,
                "your-model", "your-model", 0, 1, 0, 0, 90,
                "只要服务实现 OpenAI 兼容的 /chat/completions 即可接入，改接口地址与模型名即可");
    }

    private void aiProvider(String code, String name, String vendor, String baseUrl, String chatPath,
                            String apiKey, String models, String defaultModel, int free, int needKey,
                            int localFlag, int enabled, int sortNo, String remark) {
        com.qtech.mes.entity.SysAiProvider p = new com.qtech.mes.entity.SysAiProvider();
        p.setProviderCode(code);
        p.setProviderName(name);
        p.setVendor(vendor);
        p.setBaseUrl(baseUrl);
        p.setChatPath(chatPath);
        p.setApiKey(apiKey);
        p.setModels(models);
        p.setDefaultModel(defaultModel);
        p.setFreeFlag(free);
        p.setNeedKey(needKey);
        p.setLocalFlag(localFlag);
        p.setEnabled(enabled);
        p.setSortNo(sortNo);
        p.setRemark(remark);
        aiProviderMapper.insert(p);
    }

    private void seedSpcParams() {
        spc("WB_TEMP", "焊线焊接温度", "WIRE_BOND", "WIRE_BOND", "℃", 110, 120, 100,
                "温度不可超过 120℃，避免热固胶失效");
        spc("WB_PULL", "金线拉力", "WIRE_BOND", "WIRE_BOND", "gf", 8, 12, 6,
                "BSOB 模式拉力要求不小于 6gf");
        spc("WB_POWER", "焊线功率", "WIRE_BOND", "WIRE_BOND", "mA", 65, 75, 55,
                "该设备功率以 mA 计量");
        spc("PLASMA_ANGLE", "等离子水滴角", "PLASMA", "PLASMA", "度", 12, 20, 5,
                "清洗后水滴角应降至 20 度以内");
        spc("PLASMA_PRESSURE", "等离子腔体气压", "PLASMA", "PLASMA", "Pa", 50, 60, 40,
                "现场设定值 50Pa");
        spc("AA_CPS", "AA对比度CPS分数", "AA", "AA", "分", 95, 100, 85,
                "四角 CPS 曲线越重合越好");
        spc("AA_CENTER", "AA光学中心偏差", "AA", "AA", "px", 1, 3, 0,
                "控制在正负 3 像素内（约 2.4μm）");
        spc("MOUNT_VAC", "贴片吸嘴真空值", "MOUNT", "SMT_MOUNT", "kPa", 75, 90, 60,
                "真空度不足会导致抛料");
    }

    private void spc(String code, String name, String processCode, String deviceType, String unit,
                     double target, double usl, double lsl, String desc) {
        BaseSpcParam p = new BaseSpcParam();
        p.setParamCode(code);
        p.setParamName(name);
        p.setProcessCode(processCode);
        p.setDeviceType(deviceType);
        p.setUnit(unit);
        p.setTargetValue(BigDecimal.valueOf(target));
        p.setUsl(BigDecimal.valueOf(usl));
        p.setLsl(BigDecimal.valueOf(lsl));
        p.setSampleSize(5);
        p.setDescription(desc);
        spcParamMapper.insert(p);
    }

    // ------------------------------------------------------------ 业务数据 --

    private void seedBusinessData() {
        LocalDate today = LocalDate.now();
        String d5 = today.minusDays(5).format(YYYYMMDD);

        // 历史工单：先按"已创建"建单，走完齐套→换线→开工流程后再关闭，贴合真实业务流程
        ProdWorkOrder wo1 = order("WO" + d5 + "001", "CAM-2M-01",
                "200万像素摄像头模组(屏下指纹版)", 100, MesConst.Wo.CREATED, "客户A",
                "PRG-CAM-2M-01-V2.3", today.minusDays(5), today.minusDays(3));
        ProdWorkOrder wo2 = order(null, "CAM-2M-01", "200万像素摄像头模组(屏下指纹版)",
                120, MesConst.Wo.CREATED, "客户A", "PRG-CAM-2M-01-V2.3", today, today.plusDays(1));
        ProdWorkOrder wo3 = order(null, "CAM-13M-AA-01", "1300万像素大光圈AA模组",
                300, MesConst.Wo.CREATED, "客户B", "PRG-CAM-13M-AA-01-V1.4", today, today.plusDays(2));
        ProdWorkOrder wo4 = order(null, "CAM-8M-01", "800万像素摄像头模组",
                400, MesConst.Wo.CREATED, "客户C", "PRG-CAM-8M-01-V1.1",
                today.plusDays(1), today.plusDays(3));
        // 两个已完工的历史工单：保留完整过站、上料与报工，供趋势、追溯和工单达成率使用
        ProdWorkOrder wo5 = order(null, "CAM-8M-01", "800万像素摄像头模组",
                20, MesConst.Wo.CREATED, "客户C", "PRG-CAM-8M-01-V1.1",
                today.minusDays(8), today.minusDays(7));
        ProdWorkOrder wo6 = order(null, "CAM-13M-AA-01", "1300万像素大光圈AA模组",
                20, MesConst.Wo.CREATED, "客户B", "PRG-CAM-13M-AA-01-V1.4",
                today.minusDays(7), today.minusDays(6));

        // 物料入库
        stockInAll(wo1);
        stockInAll(wo2);
        stockInAll(wo3);
        stockInAll(wo4);
        stockInAll(wo5);
        stockInAll(wo6);
        workOrderService.kitCheck(wo3.getWoNo());
        workOrderService.kitCheck(wo5.getWoNo());
        workOrderService.kitCheck(wo6.getWoNo());
        // 800万镜头故意备料不足，用于演示"齐套校验不通过"
        BaseMaterial lens8m = materialMapper.selectOne(new LambdaQueryWrapper<BaseMaterial>()
                .eq(BaseMaterial::getMaterialCode, "LENS-8M-F18"));
        lens8m.setStockQty(BigDecimal.valueOf(120));
        materialMapper.updateById(lens8m);
        workOrderService.kitCheck(wo4.getWoNo());

        // 扫码上料（走真实防错逻辑）
        actAs("王小丽", MesConst.Role.OPERATOR);
        feedAll(wo1);
        feedAll(wo2);
        actAs("陈明", MesConst.Role.OPERATOR);
        feedAll(wo3);
        feedAll(wo5);
        feedAll(wo6);
        UserContext.set(adminUser());

        // 换线防错校验
        lineChange(wo1, "PRG-CAM-2M-01-V2.3", "李班长");
        lineChange(wo2, "PRG-CAM-2M-01-V2.3", "李班长");
        lineChange(wo3, "PRG-CAM-13M-AA-01-V1.4", "李班长");
        lineChange(wo5, "PRG-CAM-8M-01-V1.1", "李班长");
        lineChange(wo6, "PRG-CAM-13M-AA-01-V1.4", "李班长");
        // 一条被拦截的换线记录，体现防错拦截效果
        lineChange(wo2, "PRG-CAM-13M-AA-01-V1.4", "陈明");

        List<BaseProcess> route2M = routeOf("CAM-2M-01");
        // 每个工单的二维码序号独立编号，符合真实的建码规则
        int snOfWo1 = 1;
        List<String[]> wo1DefectUnits = new ArrayList<>();
        // 历史工单：57 个良品 + 3 个不良
        for (int i = 0; i < 57; i++) {
            seedUnit(wo1, "CAM-2M-01", route2M, snOfWo1++, route2M.size(), null,
                    MesConst.Wip.FINISHED, today.minusDays(5).atTime(8, 0).plusMinutes(i * 7L));
        }
        for (int i = 0; i < 3; i++) {
            BaseProcess fail = route2M.get(route2M.size() - 3);
            wo1DefectUnits.add(new String[]{
                    seedUnit(wo1, "CAM-2M-01", route2M, snOfWo1++, 0, fail, MesConst.Wip.DEFECT,
                            today.minusDays(4).atTime(9, 0).plusMinutes(i * 30L)),
                    fail.getProcessCode()});
        }
        wo1.setDoneQty(60);
        wo1.setGoodQty(57);
        wo1.setDefectQty(3);
        workOrderMapper.updateById(wo1);

        // 当前在产工单：40 个良品 + 8 个不良 + 在制
        int snOfWo2 = 1;
        List<String[]> wo2DefectUnits = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            seedUnit(wo2, "CAM-2M-01", route2M, snOfWo2++, route2M.size(), null,
                    MesConst.Wip.FINISHED, today.atTime(7, 30).plusMinutes(i * 9L));
        }
        for (int i = 0; i < 8; i++) {
            BaseProcess fail = route2M.get(4 + random.nextInt(8));
            wo2DefectUnits.add(new String[]{
                    seedUnit(wo2, "CAM-2M-01", route2M, snOfWo2++, 0, fail, MesConst.Wip.DEFECT,
                            today.atTime(8, 0).plusMinutes(i * 20L)),
                    fail.getProcessCode()});
        }
        for (int i = 0; i < 32; i++) {
            int passed = 2 + random.nextInt(route2M.size() - 3);
            seedUnit(wo2, "CAM-2M-01", route2M, snOfWo2++, passed, null, MesConst.Wip.WAITING,
                    today.atTime(9, 0).plusMinutes(i * 6L));
        }
        wo2.setDoneQty(40);
        wo2.setGoodQty(38);
        wo2.setDefectQty(10);
        workOrderMapper.updateById(wo2);

        // 今日第二单：1300 万 AA 模组今日完工 80 台，让「今日产量 / 7 日趋势」有真实数据
        List<BaseProcess> routeAA = routeOf("CAM-13M-AA-01");
        int snOfWo3 = 1;
        for (int i = 0; i < 80; i++) {
            seedUnit(wo3, "CAM-13M-AA-01", routeAA, snOfWo3++, routeAA.size(), null,
                    MesConst.Wip.FINISHED, today.atTime(8, 0).plusMinutes(i * 5L));
        }
        for (int i = 0; i < 10; i++) {
            seedUnit(wo3, "CAM-13M-AA-01", routeAA, snOfWo3++, 2 + random.nextInt(6), null,
                    MesConst.Wip.WAITING, today.atTime(13, 0).plusMinutes(i * 7L));
        }
        wo3.setDoneQty(80);
        wo3.setGoodQty(78);
        wo3.setDefectQty(2);
        workOrderMapper.updateById(wo3);

        // 历史完工工单：完整过站履历，完工时间分别落在 8 天前与 7 天前
        List<BaseProcess> route8M = routeOf("CAM-8M-01");
        int snOfWo5 = 1;
        for (int i = 0; i < 20; i++) {
            seedUnit(wo5, "CAM-8M-01", route8M, snOfWo5++, route8M.size(), null,
                    MesConst.Wip.FINISHED, today.minusDays(8).atTime(8, 0).plusMinutes(i * 11L));
        }
        wo5.setDoneQty(20);
        wo5.setGoodQty(20);
        wo5.setDefectQty(0);
        workOrderMapper.updateById(wo5);

        int snOfWo6 = 1;
        for (int i = 0; i < 20; i++) {
            seedUnit(wo6, "CAM-13M-AA-01", routeAA, snOfWo6++, routeAA.size(), null,
                    MesConst.Wip.FINISHED, today.minusDays(7).atTime(8, 0).plusMinutes(i * 12L));
        }
        wo6.setDoneQty(20);
        wo6.setGoodQty(20);
        wo6.setDefectQty(0);
        workOrderMapper.updateById(wo6);

        workOrderService.start(wo1.getWoNo());
        workOrderService.start(wo2.getWoNo());
        workOrderService.start(wo3.getWoNo());
        workOrderService.changeStatus(wo1.getWoNo(), MesConst.Wo.CLOSED);
        ProdWorkOrder closedWo1 = workOrderMapper.selectById(wo1.getId());
        closedWo1.setActualStartTime(today.minusDays(5).atTime(8, 5));
        closedWo1.setActualEndTime(today.minusDays(3).atTime(19, 30));
        workOrderMapper.updateById(closedWo1);

        workOrderService.start(wo5.getWoNo());
        workOrderService.changeStatus(wo5.getWoNo(), MesConst.Wo.CLOSED);
        ProdWorkOrder closedWo5 = workOrderMapper.selectById(wo5.getId());
        closedWo5.setActualStartTime(today.minusDays(8).atTime(8, 5));
        closedWo5.setActualEndTime(today.minusDays(7).atTime(18, 30));
        workOrderMapper.updateById(closedWo5);

        workOrderService.start(wo6.getWoNo());
        workOrderService.changeStatus(wo6.getWoNo(), MesConst.Wo.CLOSED);
        ProdWorkOrder closedWo6 = workOrderMapper.selectById(wo6.getId());
        closedWo6.setActualStartTime(today.minusDays(7).atTime(8, 5));
        closedWo6.setActualEndTime(today.minusDays(6).atTime(18, 30));
        workOrderMapper.updateById(closedWo6);

        List<QcDefect> defects = seedDefects(wo1, wo2, today, wo1DefectUnits, wo2DefectUnits);
        seedInspections(wo2, today);
        seedSpcData(wo1, wo2, today);
        seedDeviceDaily(today);
        seedFaults(today);
        seedFives(today);
        seedAlarms(defects);
        seedHistoricalOutput(today);
    }

    /**
     * 历史完工报工：只写整机完工行（reportType=AUTO），不逐颗生成过站日志。
     * 目的：让「近 7 日产量与良率趋势」「工单达成率」有连续、可解释的数据；
     * 当天数据仍由 seedUnit 逐颗过站产生，保证可追溯。
     */
    private void seedHistoricalOutput(LocalDate today) {
        String[][] products = {
                {"CAM-2M-01", "200万像素摄像头模组(屏下指纹版)", "95"},
                {"CAM-13M-AA-01", "1300万像素大光圈AA模组", "72"},
                {"CAM-8M-01", "800万像素摄像头模组", "48"}
        };
        for (int day = 6; day >= 1; day--) {
            LocalDate d = today.minusDays(day);
            String woNo = "WO" + d.format(YYYYMMDD) + "H" + day;
            for (String[] p : products) {
                int base = Integer.parseInt(p[2]);
                int good = base + random.nextInt(21) - 8;
                int defect = 1 + random.nextInt(5);
                ProdReport r = new ProdReport();
                r.setWoNo(woNo);
                r.setProductCode(p[0]);
                r.setReportType("AUTO");
                r.setGoodQty(good);
                r.setDefectQty(defect);
                r.setScrapQty(0);
                r.setOperator("系统自动报工");
                r.setShift("DAY");
                r.setReportTime(d.atTime(17, 30));
                r.setRemark("历史完工报工（演示数据）");
                reportMapper.insert(r);
            }
        }
    }

    private ProdWorkOrder order(String woNo, String productCode, String productName, int plan,
                                String status, String customer, String program,
                                LocalDate planStart, LocalDate planEnd) {
        ProdWorkOrder wo = new ProdWorkOrder();
        if (woNo == null) {
            long count = workOrderMapper.selectCount(null);
            wo.setWoNo("WO" + LocalDate.now().format(YYYYMMDD) + String.format("%03d", count + 1));
        } else {
            wo.setWoNo(woNo);
        }
        wo.setProductCode(productCode);
        wo.setProductName(productName);
        wo.setPlanQty(plan);
        wo.setDoneQty(0);
        wo.setGoodQty(0);
        wo.setDefectQty(0);
        wo.setScrapQty(0);
        wo.setStatus(status);
        wo.setLineCode("COB-L1");
        wo.setCustomer(customer);
        wo.setPriority("NORMAL");
        wo.setProgramVersion(program);
        wo.setPlanStartTime(planStart.atTime(8, 0));
        wo.setPlanEndTime(planEnd.atTime(20, 0));
        if (!planStart.isAfter(LocalDate.now())) {
            wo.setActualStartTime(planStart.atTime(8, 5));
        }
        if (MesConst.Wo.CLOSED.equals(status)) {
            wo.setActualEndTime(planEnd.atTime(19, 30));
        }
        wo.setCreatedBy("李班长");
        wo.setCreateTime(planStart.atTime(8, 0));
        wo.setUpdateTime(LocalDateTime.now());
        workOrderMapper.insert(wo);
        return wo;
    }

    private void stockInAll(ProdWorkOrder wo) {
        List<BaseBom> boms = bomMapper.selectList(new LambdaQueryWrapper<BaseBom>()
                .eq(BaseBom::getProductCode, wo.getProductCode()));
        String batchDate = LocalDate.now().minusDays(7).format(DateTimeFormatter.ofPattern("yyMMdd"));
        for (BaseBom b : boms) {
            double qty = switch (b.getMaterialCode()) {
                case "SOLDER-PASTE-01" -> 15;
                case "GOLD-WIRE-08" -> 3;
                case "UV-GLUE-001" -> 8;
                case "LENS-8M-F18" -> 500;
                default -> 20000;
            };
            materialService.stockIn(b.getMaterialCode(), "B" + batchDate + "-" + b.getMaterialCode(),
                    BigDecimal.valueOf(qty), b.getMaterialName());
        }
    }

    /** 按 BOM 逐颗扫码上料 */
    private void feedAll(ProdWorkOrder wo) {
        List<BaseBom> boms = bomMapper.selectList(new LambdaQueryWrapper<BaseBom>()
                .eq(BaseBom::getProductCode, wo.getProductCode()));
        String batchDate = LocalDate.now().minusDays(7).format(DateTimeFormatter.ofPattern("yyMMdd"));
        for (BaseBom b : boms) {
            MaterialFeedRequest req = new MaterialFeedRequest();
            req.setWoNo(wo.getWoNo());
            req.setMaterialCode(b.getMaterialCode());
            req.setMaterialBatch("B" + batchDate + "-" + b.getMaterialCode());
            req.setReelQty(BigDecimal.valueOf(switch (b.getMaterialCode()) {
                case "SOLDER-PASTE-01" -> 5;
                case "GOLD-WIRE-08" -> 1;
                case "UV-GLUE-001" -> 3;
                case "LENS-8M-F18" -> 50;
                default -> 2000;
            }));
            req.setSlotNo(b.getSlotDesc());
            req.setProcessCode(b.getProcessCode());
            materialService.feed(req);
        }
    }

    private void lineChange(ProdWorkOrder wo, String programVersion, String operator) {
        LineChangeRequest req = new LineChangeRequest();
        req.setWoNo(wo.getWoNo());
        req.setLineCode(wo.getLineCode());
        req.setLastProductCode("CAM-2M-01");
        req.setProgramVersion(programVersion);
        req.setRemark("换线校验操作人：" + operator);
        actAs(operator, MesConst.Role.OPERATOR);
        workOrderService.lineChangeCheck(req);
        UserContext.set(adminUser());
    }

    private List<BaseProcess> routeOf(String productCode) {
        List<BaseProductRoute> routes = routeMapper.selectList(new LambdaQueryWrapper<BaseProductRoute>()
                .eq(BaseProductRoute::getProductCode, productCode)
                .orderByAsc(BaseProductRoute::getSeqNo));
        List<BaseProcess> result = new ArrayList<>();
        for (BaseProductRoute r : routes) {
            BaseProcess p = processMapper.selectOne(new LambdaQueryWrapper<BaseProcess>()
                    .eq(BaseProcess::getProcessCode, r.getProcessCode()));
            if (p != null) {
                result.add(p);
            }
        }
        return result;
    }

    /** 取某设备类型下的第一台设备（用于给过站记录挂设备号） */
    private String firstDeviceOf(String deviceType) {
        if (deviceType == null) {
            return null;
        }
        BaseDevice d = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceType, deviceType).last("limit 1"));
        return d == null ? null : d.getDeviceCode();
    }

    /**
     * 生成一个产品的完整过站履历。
     * passedSteps：已通过的工序数量；failProcess 非空表示在该工序判为不良。
     */
    private String seedUnit(ProdWorkOrder wo, String productCode, List<BaseProcess> route, int sn,
                            int passedSteps, BaseProcess failProcess, String status,
                            LocalDateTime startTime) {
        String snCode = wo.getWoNo() + "-" + String.format("%05d", sn);
        int failIdx = -1;
        for (int i = 0; i < route.size(); i++) {
            if (failProcess != null && route.get(i).getProcessCode().equals(failProcess.getProcessCode())) {
                failIdx = i;
                break;
            }
        }
        int steps = failIdx >= 0 ? failIdx + 1 : passedSteps;
        LocalDateTime cursor = startTime;
        for (int i = 0; i < steps; i++) {
            BaseProcess process = route.get(i);
            boolean isFail = i == failIdx;
            long minutes = process.getStdCycleTime() == null ? 1
                    : Math.max(1, process.getStdCycleTime().longValue() / 60);
            LocalDateTime out = cursor.plusMinutes(minutes);
            String deviceCode = firstDeviceOf(process.getDeviceType());
            String operator = i % 2 == 0 ? "王小丽" : "陈明";

            ProdWipLog wl = new ProdWipLog();
            wl.setSn(snCode);
            wl.setWoNo(wo.getWoNo());
            wl.setProcessCode(process.getProcessCode());
            wl.setProcessName(process.getProcessName());
            wl.setSeqNo(i);
            wl.setResult(isFail ? MesConst.Result.FAIL : MesConst.Result.PASS);
            wl.setDeviceCode(deviceCode);
            wl.setOperator(operator);
            wl.setInTime(cursor);
            wl.setOutTime(out);
            wl.setDurationSec((int) Duration.between(cursor, out).getSeconds());
            wipLogMapper.insert(wl);

            ProdReport report = new ProdReport();
            report.setWoNo(wo.getWoNo());
            report.setProductCode(productCode);
            report.setProcessCode(process.getProcessCode());
            report.setSn(snCode);
            report.setReportType("PROCESS");
            report.setGoodQty(isFail ? 0 : 1);
            report.setDefectQty(isFail ? 1 : 0);
            report.setScrapQty(0);
            report.setOperator(operator);
            report.setDeviceCode(deviceCode);
            report.setReportTime(out);
            reportMapper.insert(report);
            cursor = out.plusMinutes(2);
            if (isFail) {
                break;
            }
        }

        if (MesConst.Wip.FINISHED.equals(status)) {
            ProdReport fin = new ProdReport();
            fin.setWoNo(wo.getWoNo());
            fin.setProductCode(productCode);
            fin.setSn(snCode);
            fin.setReportType("AUTO");
            fin.setGoodQty(1);
            fin.setDefectQty(0);
            fin.setScrapQty(0);
            fin.setOperator("王小丽");
            fin.setReportTime(cursor);
            reportMapper.insert(fin);
        }

        ProdWip wip = new ProdWip();
        wip.setSn(snCode);
        wip.setWoNo(wo.getWoNo());
        wip.setProductCode(productCode);
        wip.setTotalStep(route.size());
        wip.setStatus(status);
        wip.setLineCode(wo.getLineCode());
        wip.setHoldFlag(0);
        wip.setVersion(0);
        wip.setCreateTime(startTime);
        wip.setUpdateTime(cursor);
        if (failIdx >= 0) {
            // 不良品停在发生不良的工序，QC 放行返修后可重新过站复测
            wip.setFinishStep(failIdx);
            wip.setCurrentProcessCode(failProcess.getProcessCode());
            wip.setCurrentSeqNo(failIdx);
        } else if (MesConst.Wip.FINISHED.equals(status)) {
            wip.setFinishStep(route.size());
            wip.setCurrentProcessCode(null);
            wip.setCurrentSeqNo(null);
        } else {
            wip.setFinishStep(passedSteps);
            wip.setCurrentProcessCode(route.get(passedSteps).getProcessCode());
            wip.setCurrentSeqNo(passedSteps);
            if (passedSteps + 1 < route.size()) {
                wip.setNextProcessCode(route.get(passedSteps + 1).getProcessCode());
            }
        }
        wipMapper.insert(wip);
        return snCode;
    }

    /** 工序编码 -> 设备类型（用于给过站记录挂设备号） */
    private String deviceTypeOfProcess(String processCode) {
        return switch (processCode == null ? "" : processCode) {
            case "PRINT" -> "SMT_PRINT";
            case "MOUNT" -> "SMT_MOUNT";
            case "FINAL_QA" -> "TEST";
            case "PCB_MARK" -> "SMT_MARK";
            default -> processCode;
        };
    }

    private List<QcDefect> seedDefects(ProdWorkOrder wo1, ProdWorkOrder wo2, LocalDate today,
                                       List<String[]> wo1DefectUnits, List<String[]> wo2DefectUnits) {
        Map<String, BaseDefect> types = new LinkedHashMap<>();
        defectTypeMapper.selectList(new LambdaQueryWrapper<>())
                .forEach(t -> types.put(t.getDefectCode(), t));
        String[] others = {"GL_OVERFLOW", "MNT_OFFSET", "SPI_SHORT", "QA_DIRTY", "XRAY_VOID",
                "MNT_TOMBSTONE", "AA_CENTER", "WB_NECK", "GL_BUBBLE", "PL_ANGLE"};
        List<QcDefect> created = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            // 让前几类不良高频出现，形成典型的柏拉图分布
            String code = i < 8 ? "WB_PULL_LOW" : (i < 14 ? "AA_CPS" : (i < 18 ? "GL_OVERFLOW"
                    : others[i % others.length]));
            BaseDefect type = types.get(code);
            if (type == null) {
                continue;
            }
            boolean historical = i >= 20;
            ProdWorkOrder wo = historical ? wo1 : wo2;
            // 不良记录挂在真实存在的不良在制品上，保证追溯链路完整
            List<String[]> units = historical ? wo1DefectUnits : wo2DefectUnits;
            String[] unit = units.get(i % units.size());
            QcDefect d = new QcDefect();
            d.setDefectNo("DF" + today.format(MMdd) + String.format("%04d", i + 1));
            d.setWoNo(wo.getWoNo());
            d.setSn(unit[0]);
            d.setProductCode(wo.getProductCode());
            d.setProcessCode(unit[1]);
            d.setDeviceCode(firstDeviceOf(deviceTypeOfProcess(unit[1])));
            d.setDefectCode(code);
            d.setDefectName(type.getDefectName());
            d.setDefectQty(1);
            d.setDefectDesc(type.getDescription());
            d.setDiscoverer("刘质检");
            d.setDiscoverTime((historical ? today.minusDays(2) : today).atTime(9, 0)
                    .plusMinutes(i * 17L));
            boolean closed = i % 3 == 0;
            d.setHandleStatus(closed ? MesConst.Defect.CLOSED : MesConst.Defect.OPEN);
            if (closed) {
                d.setHandleType(MesConst.Defect.TYPE_REPAIR);
                d.setOwner("赵工");
                d.setCloseTime(d.getDiscoverTime().plusHours(6));
                d.setCostMinutes(360);
                d.setVerifyResult("更换劈刀并重新校机后连续 50 颗拉力实测不小于 7gf，改善有效");
            }
            defectMapper.insert(d);
            created.add(d);
        }

        // 一条完整的 5Why 根因分析案例
        QcDefect caseItem = defectMapper.selectOne(new LambdaQueryWrapper<QcDefect>()
                .orderByAsc(QcDefect::getId).last("limit 1"));
        if (caseItem != null) {
            caseItem.setWhy1("为什么 200 万模组终检出现成像模糊？—— 焊线拉力不足导致金线颈部微裂");
            caseItem.setWhy2("为什么焊线拉力不足？—— 焊接功率偏低，金球未充分熔合");
            caseItem.setWhy3("为什么焊接功率偏低？—— 换线时未按新版程序确认功率参数");
            caseItem.setWhy4("为什么未确认功率参数？—— 换线防错只比对了程序版本号");
            caseItem.setWhy5("为什么只比对版本号？—— 参数比对项清单中未纳入焊线功率字段");
            caseItem.setRootCause("换线防错系统的参数比对项不完整，焊线功率与温度未纳入必检项");
            caseItem.setCountermeasure("1) 将焊线功率、温度纳入换线校验必检参数；"
                    + "2) 换线后首件必须做拉力测试并录入 SPC；3) 每周复核参数比对规则");
            caseItem.setOwner("赵工");
            caseItem.setDueDate(LocalDateTime.now().plusDays(7));
            caseItem.setHandleStatus(MesConst.Defect.HANDLING);
            defectMapper.updateById(caseItem);
        }
        return created;
    }

    private void seedInspections(ProdWorkOrder wo, LocalDate today) {
        String[] types = {"SPI", "AOI", "XRAY", "FIRST_ARTICLE", "PATROL", "FINAL"};
        for (int i = 0; i < 40; i++) {
            String type = types[i % types.length];
            QcInspect ins = new QcInspect();
            ins.setWoNo(wo.getWoNo());
            ins.setSn(wo.getWoNo() + "-" + String.format("%05d", i + 1));
            ins.setProductCode(wo.getProductCode());
            ins.setProcessCode(switch (type) {
                case "SPI" -> "SPI";
                case "AOI" -> "AOI";
                case "XRAY" -> "XRAY";
                default -> "FINAL_QA";
            });
            ins.setInspectType(type);
            ins.setDeviceCode(firstDeviceOf(ins.getProcessCode()));
            ins.setSampleQty(5);
            boolean ng = i % 9 == 0;
            ins.setDefectQty(ng ? 1 : 0);
            ins.setResult(ng ? MesConst.Result.NG : MesConst.Result.PASS);
            ins.setDefectCode(ng ? "QA_DIRTY" : null);
            ins.setDefectDesc(ng ? "表面脏污" : null);
            ins.setInspector("刘质检");
            ins.setInspectTime(today.atTime(8, 0).plusMinutes(i * 13L));
            inspectMapper.insert(ins);
        }
    }

    private void seedSpcData(ProdWorkOrder wo1, ProdWorkOrder wo2, LocalDate today) {
        List<BaseSpcParam> params = spcParamMapper.selectList(new LambdaQueryWrapper<>());
        for (BaseSpcParam param : params) {
            double target = param.getTargetValue().doubleValue();
            double sd = Math.abs(target) * 0.035 + 0.05;
            for (int day = 6; day >= 0; day--) {
                ProdWorkOrder wo = day <= 2 ? wo2 : wo1;
                for (int i = 0; i < 6; i++) {
                    double value = target + random.nextGaussian() * sd;
                    if (random.nextDouble() < 0.04) {
                        value = param.getUsl().doubleValue() + Math.abs(random.nextGaussian() * sd);
                    }
                    QcSpcData d = new QcSpcData();
                    d.setWoNo(wo.getWoNo());
                    d.setSn(wo.getWoNo() + "-" + String.format("%05d", i + 1));
                    d.setProcessCode(param.getProcessCode());
                    d.setDeviceCode(firstDeviceOf(param.getDeviceType()));
                    d.setParamCode(param.getParamCode());
                    d.setParamName(param.getParamName());
                    d.setParamValue(BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP));
                    d.setTargetValue(param.getTargetValue());
                    d.setUsl(param.getUsl());
                    d.setLsl(param.getLsl());
                    d.setDataSource(day == 0 ? "DEVICE" : "MANUAL");
                    d.setSampleTime(today.minusDays(day).atTime(9 + i, 10));
                    d.setOperator(day == 0 ? "设备采集" : "刘质检");
                    spcMapper.insert(d);
                }
            }
        }
    }

    private void seedDeviceDaily(LocalDate today) {
        deviceService.generateCheckPlan(today);
        int idx = 0;
        for (DeviceCheck check : checkMapper.selectList(new LambdaQueryWrapper<DeviceCheck>()
                .eq(DeviceCheck::getPlanDate, today))) {
            idx++;
            if (idx % 3 == 0) {
                continue;   // 留一部分未点检，演示"待点检"提醒
            }
            check.setCheckDate(today.atTime(7, 20));
            check.setChecker(idx % 2 == 0 ? "王小丽" : "陈明");
            check.setResult(MesConst.Result.OK);
            check.setStatus("DONE");
            checkMapper.updateById(check);
        }
        deviceService.generateMaintainPlan(today);
        for (DeviceMaintain m : maintainMapper.selectList(new LambdaQueryWrapper<>())) {
            if (random.nextBoolean()) {
                m.setActualDate(LocalDateTime.now().minusDays(1));
                m.setMaintainer("赵工");
                m.setStatus("DONE");
                m.setCost(BigDecimal.valueOf(200 + random.nextInt(800)));
                maintainMapper.updateById(m);
            }
        }
        seedOee(today);
    }

    /**
     * 演示用 OEE：按班次计划与设备计数器口径生成，保证三因子与总分自洽。
     * 真实项目接入设备采集后，改由 autoCalcDaily/PLC 取数，公式不变。
     */
    private void seedOee(LocalDate today) {
        List<BaseDevice> devices = deviceMapper.selectList(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getStatus, "RUNNING"));
        for (BaseDevice device : devices) {
            int ideal = switch (device.getDeviceType() == null ? "" : device.getDeviceType()) {
                case "SMT_MARK" -> 20;
                case "SMT_PRINT" -> 40;
                case "BAKE" -> 120;
                case "SPI" -> 25;
                case "SMT_MOUNT" -> 60;
                case "AOI" -> 30;
                case "XRAY" -> 45;
                case "PLASMA" -> 300;
                case "WIRE_BOND" -> 90;
                case "DISPENSE" -> 45;
                case "AA" -> 150;
                case "UV" -> 30;
                case "TEST" -> 60;
                case "PACK" -> 30;
                default -> 60;
            };
            for (int day = 6; day >= 0; day--) {
                int plan = 480;
                double availabilityTarget = 0.90 + random.nextDouble() * 0.06;
                int run = (int) Math.round(plan * availabilityTarget);
                int down = plan - run;
                double qualityTarget = 0.975 + random.nextDouble() * 0.02;
                double oeeTarget = 0.64 + random.nextDouble() * 0.16;
                double performanceTarget = Math.min(0.98, oeeTarget / (availabilityTarget * qualityTarget));
                int total = (int) Math.round(performanceTarget * run * 60.0 / ideal);
                int good = (int) Math.round(total * qualityTarget);
                BigDecimal availability = BigDecimal.valueOf(run)
                        .divide(BigDecimal.valueOf(plan), 4, RoundingMode.HALF_UP);
                BigDecimal quality = BigDecimal.valueOf(good)
                        .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
                BigDecimal performance = BigDecimal.valueOf(ideal)
                        .multiply(BigDecimal.valueOf(total))
                        .divide(BigDecimal.valueOf(run * 60L), 4, RoundingMode.HALF_UP)
                        .min(BigDecimal.ONE);

                DeviceOee row = new DeviceOee();
                row.setDeviceCode(device.getDeviceCode());
                row.setDeviceName(device.getDeviceName());
                row.setStatDate(today.minusDays(day));
                row.setShift("DAY");
                row.setPlanMinutes(plan);
                row.setRunMinutes(run);
                row.setDownMinutes(down);
                row.setIdealCycleTime(BigDecimal.valueOf(ideal));
                row.setTotalQty(total);
                row.setGoodQty(good);
                row.setAvailability(availability);
                row.setPerformance(performance);
                row.setQuality(quality);
                row.setOee(availability.multiply(performance).multiply(quality)
                        .setScale(4, RoundingMode.HALF_UP));
                row.setRemark("演示数据：班次计划 + 设备计数器口径");
                oeeMapper.insert(row);
            }
        }
    }

    private void seedFaults(LocalDate today) {
        DeviceFault closed = new DeviceFault();
        closed.setFaultNo("FT" + today.minusDays(2).format(YYYYMMDD) + "001");
        closed.setDeviceCode("COB-WB-01");
        closed.setDeviceName("自动焊线机(BSOB)");
        closed.setFaultType("机械故障");
        closed.setFaultLevel("HIGH");
        closed.setFaultDesc("劈刀寿命达到 350 万次，设备自动报警停机");
        closed.setFaultTime(today.minusDays(2).atTime(10, 15));
        closed.setReporter("王小丽");
        closed.setEngineer("赵工");
        closed.setHandleDesc("更换新劈刀并重新校机，试焊 20 颗拉力合格后恢复生产");
        closed.setRecoverTime(today.minusDays(2).atTime(11, 40));
        closed.setDownMinutes(85);
        closed.setStatus("CLOSED");
        faultMapper.insert(closed);

        DeviceFault open = new DeviceFault();
        open.setFaultNo("FT" + today.format(YYYYMMDD) + "001");
        open.setDeviceCode("SMT-MNT-02");
        open.setDeviceName("松下NPM贴片机");
        open.setFaultType("吸嘴异常");
        open.setFaultLevel("MIDDLE");
        open.setFaultDesc("吸嘴真空值低于阈值，连续抛料，抛料率 3.2%");
        open.setFaultTime(today.atTime(10, 5));
        open.setReporter("陈明");
        open.setEngineer("赵工");
        open.setStatus("OPEN");
        faultMapper.insert(open);
        BaseDevice device = deviceMapper.selectOne(new LambdaQueryWrapper<BaseDevice>()
                .eq(BaseDevice::getDeviceCode, "SMT-MNT-02"));
        device.setStatus("FAULT");
        deviceMapper.updateById(device);
    }

    /**
     * 设备健康风险的可复现高危样本：给 COB-AA-01 补 6 天内的 12 条故障（合计 399 分钟）
     * 与 5 条逾期未点检，使四因子评分稳定落在 70 分「高」档，便于评委现场复现。
     */
    private void seedHealthScenario(LocalDate today) {
        int[] dayOffsets = {5, 5, 4, 4, 4, 3, 3, 2, 2, 1, 1, 1};
        int[] downMinutes = {35, 28, 42, 31, 26, 38, 45, 33, 29, 36, 24, 32};
        String[] faultTypes = {"光路异常", "机械故障", "精度超差", "程序异常", "电气故障", "精度超差",
                "机械故障", "光路异常", "程序异常", "电气故障", "精度超差", "机械故障"};
        String[] descriptions = {
                "AA 对位相机成像偏暗，对位误差超 8μm",
                "XY 平台回零异响，定位重复精度下降",
                "首件对位偏移 12μm，判定超差停机校准",
                "对位程序版本回滚后参数丢失，需重新导入",
                "光源驱动板通讯中断，重启后恢复",
                "连续 3 片对位偏差超限，触发停机校准",
                "吸嘴夹爪气缸漏气，更换密封圈",
                "镜头保护镜片污染，清洁后复测通过",
                "MES 下发配方解析失败，手工补录",
                "安全门联锁误动作，传感器复位",
                "换型后基准未重标定，对位偏移 10μm",
                "传送轨道皮带打滑，张紧后恢复"};
        String[] levels = {"HIGH", "MID", "HIGH", "LOW", "MID", "HIGH", "MID", "MID", "LOW", "MID", "HIGH", "MID"};
        for (int i = 0; i < dayOffsets.length; i++) {
            LocalDate day = today.minusDays(dayOffsets[i]);
            LocalDateTime start = day.atTime(8 + (i % 4) * 3, 10 + (i * 7) % 40);
            DeviceFault fault = new DeviceFault();
            fault.setFaultNo("FT" + day.format(YYYYMMDD) + String.format("%03d", i + 1));
            fault.setDeviceCode("COB-AA-01");
            fault.setDeviceName("AA主动对准设备");
            fault.setFaultType(faultTypes[i]);
            fault.setFaultLevel(levels[i]);
            fault.setFaultDesc(descriptions[i]);
            fault.setFaultTime(start);
            fault.setReporter("王小丽");
            fault.setEngineer("赵工");
            fault.setHandleDesc("现场处理并复测通过");
            fault.setRecoverTime(start.plusMinutes(downMinutes[i]));
            fault.setDownMinutes(downMinutes[i]);
            fault.setStatus("CLOSED");
            faultMapper.insert(fault);
        }
        // 补 2 条 AA 工序不良（昨天），把近期不良率顶到 3% 以上，使不良因子拿满 30 分
        BaseDefect aaCps = defectTypeMapper.selectOne(new LambdaQueryWrapper<BaseDefect>()
                .eq(BaseDefect::getDefectCode, "AA_CPS").last("limit 1"));
        ProdWip sampleWip = wipMapper.selectOne(new LambdaQueryWrapper<ProdWip>()
                .likeRight(ProdWip::getWoNo, "WO").last("limit 1"));
        for (int i = 0; i < 2; i++) {
            QcDefect d = new QcDefect();
            d.setDefectNo("DF" + today.minusDays(1).format(MMdd) + String.format("9%02d", i + 1));
            d.setWoNo(sampleWip == null ? "WO-DEMO" : sampleWip.getWoNo());
            d.setSn(sampleWip == null ? "DEMO-AA-0001" : sampleWip.getSn());
            d.setProductCode(sampleWip == null ? "CAM-13M-AA-01" : sampleWip.getProductCode());
            d.setProcessCode("AA");
            d.setDeviceCode("COB-AA-01");
            d.setDefectCode("AA_CPS");
            d.setDefectName(aaCps == null ? "CPS曲线不达标" : aaCps.getDefectName());
            d.setDefectQty(1);
            d.setDefectDesc(aaCps == null ? "对位后 CPS 曲线峰值偏移，判定不达标" : aaCps.getDescription());
            d.setDiscoverer("刘质检");
            d.setDiscoverTime(today.minusDays(1).atTime(14 + i, 20));
            d.setHandleStatus(MesConst.Defect.CLOSED);
            d.setHandleType(MesConst.Defect.TYPE_REPAIR);
            d.setOwner("赵工");
            d.setCloseTime(today.minusDays(1).atTime(18 + i, 5));
            d.setCostMinutes(90);
            defectMapper.insert(d);
        }
        String items = "光源亮度、镜头清洁度、气压值、对位基准、急停按钮";
        for (int i = 6; i >= 2; i--) {
            DeviceCheck check = new DeviceCheck();
            check.setDeviceCode("COB-AA-01");
            check.setDeviceName("AA主动对准设备");
            check.setCheckType("DAILY");
            check.setPlanDate(today.minusDays(i));
            check.setCheckItems(items);
            check.setStatus("TODO");
            check.setRemark("当班未完成，已提醒设备工程师补检");
            checkMapper.insert(check);
        }
    }

    private void seedFives(LocalDate today) {
        fives("COB车间", "SEIKETSU", "无尘服口罩佩戴不规范，露出鼻子", "王小丽",
                MesConst.Fives.CLOSED, "陈明", 12, today.minusDays(3));
        fives("SMT车间", "SEISO", "贴片机周边地面散落料带未及时清理", "陈明",
                MesConst.Fives.CLOSED, "王小丽", 10, today.minusDays(2));
        fives("COB车间", "SEITON", "料盒未按定置定位摆放，取用不便", "王小丽",
                MesConst.Fives.SUBMITTED, "陈明", null, today.minusDays(1));
        fives("COB车间", "SAFETY", "走廊堆放纸箱，阻塞消防通道", "刘质检",
                MesConst.Fives.REVIEWED, "李班长", 8, today);
        fives("SMT车间", "SEIKETSU", "设备附近使用喷剂类保养用品，违反无尘规定", "赵工",
                MesConst.Fives.ASSIGNED, "陈明", null, today);
        fives("AA车间", "SAFETY", "作业员未佩戴防静电手环操作 AA 设备", "刘质检",
                MesConst.Fives.ASSIGNED, "王小丽", null, today);
        fives("COB车间", "SEIRI", "工具柜内工具混放，缺少标识", "陈明",
                MesConst.Fives.REPORTED, null, null, today);
        fives("包装区", "SEISO", "包装区台面有灰尘，需重新擦拭", "王小丽",
                MesConst.Fives.REPORTED, null, null, today.minusDays(1));
    }

    private void fives(String area, String type, String desc, String reporter, String status,
                       String owner, Integer score, LocalDate reportDate) {
        FivesIssue issue = new FivesIssue();
        String prefix = "5S" + reportDate.format(YYYYMMDD);
        long count = issueMapper.selectCount(new LambdaQueryWrapper<FivesIssue>()
                .likeRight(FivesIssue::getIssueNo, prefix));
        issue.setIssueNo(prefix + String.format("%03d", count + 1));
        issue.setArea(area);
        issue.setLineCode(area.contains("SMT") ? "SMT-L1" : "COB-L1");
        issue.setIssueType(type);
        issue.setDescription(desc);
        issue.setReporter(reporter);
        issue.setReportTime(reportDate.atTime(9, 30));
        issue.setOwner(owner);
        issue.setDueDate(reportDate.plusDays(3).atTime(18, 0));
        issue.setStatus(status);
        issue.setScore(score);
        LocalDateTime due = reportDate.plusDays(3).atTime(18, 0);
        issue.setOverdueFlag(!MesConst.Fives.CLOSED.equals(status) && due.isBefore(LocalDateTime.now())
                ? 1 : 0);
        if (MesConst.Fives.SUBMITTED.equals(status) || MesConst.Fives.REVIEWED.equals(status)
                || MesConst.Fives.CLOSED.equals(status)) {
            issue.setFixDesc("已按要求完成整改并上传整改后照片");
            issue.setFixTime(reportDate.plusDays(1).atTime(10, 0));
        }
        if (MesConst.Fives.REVIEWED.equals(status) || MesConst.Fives.CLOSED.equals(status)) {
            issue.setAuditor("李班长");
            issue.setAuditTime(reportDate.plusDays(1).atTime(15, 0));
            issue.setAuditResult(MesConst.Fives.CLOSED.equals(status) ? "PASS" : null);
            issue.setAuditRemark(MesConst.Fives.CLOSED.equals(status)
                    ? "现场确认整改到位，同意闭环" : "已复查，待审核");
        }
        issueMapper.insert(issue);
    }

    private void seedAlarms(List<QcDefect> defects) {
        alarmService.raise(MesConst.Alarm.TYPE_DEFECT_RATE, MesConst.Alarm.LEVEL_HIGH,
                "不良率突升预警：焊线工序",
                "焊线工序近 2 小时拉力不足不良占比 26.7%，超过 5% 阈值，请立即确认劈刀与焊接功率参数",
                "PROCESS", "WIRE_BOND", MesConst.Role.TEAM_LEADER);
        alarmService.raise(MesConst.Alarm.TYPE_MAINTAIN_DUE, MesConst.Alarm.LEVEL_MIDDLE,
                "保养到期提醒：富士NXT三代贴片机",
                "该设备本月保养任务未完成，请安排过滤器清洁与 X/Y 轴润滑",
                "DEVICE", "SMT-MNT-01", MesConst.Role.EQUIPMENT_ENGINEER);
        alarmService.raise(MesConst.Alarm.TYPE_CHECK_DUE, MesConst.Alarm.LEVEL_LOW,
                "点检未完成提醒",
                "今日仍有设备点检任务未提交，请操作员尽快完成点检填报",
                "DEVICE", null, MesConst.Role.OPERATOR);
        alarmService.raise(MesConst.Alarm.TYPE_FIVES_OVERDUE, MesConst.Alarm.LEVEL_MIDDLE,
                "5S 整改逾期提醒",
                "包装区台面清洁问题已超过整改期限，请责任人尽快提交整改",
                "FIVES", null, MesConst.Role.TEAM_LEADER);
        if (!defects.isEmpty()) {
            QcDefect d = defects.get(0);
            alarmService.raise(MesConst.Alarm.TYPE_DEFECT_RATE, MesConst.Alarm.LEVEL_MIDDLE,
                    "待处理不良：" + d.getDefectName(),
                    "不良单 " + d.getDefectNo() + " 等待判定返修或报废",
                    "DEFECT", d.getDefectNo(), MesConst.Role.QC);
        }
    }
}
