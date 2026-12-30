-- ============================================================================
--  产线数字化管控系统 数据库结构 (H2 / MySQL 兼容模式)
--  表前缀说明： sys_=系统管理  base_=基础数据  prod_=生产执行
--               qc_=品质管理    device_=设备管理  fives_=5S整改
--  说明：所有脚本可重复执行，已存在则跳过。
-- ============================================================================

-- ---------------------------------------------------------------- 系统管理 --
CREATE TABLE IF NOT EXISTS sys_role (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_code   VARCHAR(32)  NOT NULL,
    role_name   VARCHAR(64)  NOT NULL,
    description VARCHAR(255),
    menus       VARCHAR(2000),
    create_time DATETIME,
    CONSTRAINT uk_sys_role_code UNIQUE (role_code)
);

CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(64)  NOT NULL,
    password        VARCHAR(128) NOT NULL,
    real_name       VARCHAR(64),
    role_code       VARCHAR(32)  NOT NULL,
    dept            VARCHAR(64),
    phone           VARCHAR(32),
    status          TINYINT DEFAULT 1,
    last_login_time DATETIME,
    create_time     DATETIME,
    update_time     DATETIME,
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

CREATE TABLE IF NOT EXISTS sys_oper_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    module      VARCHAR(64),
    action      VARCHAR(64),
    biz_no      VARCHAR(128),
    operator    VARCHAR(64),
    ip          VARCHAR(64),
    params      VARCHAR(2000),
    result_code INT,
    cost_ms     BIGINT,
    create_time DATETIME
);
CREATE INDEX IF NOT EXISTS idx_oper_log_time ON sys_oper_log (create_time);

-- ---------------------------------------------------------------- 基础数据 --
CREATE TABLE IF NOT EXISTS base_material (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_code VARCHAR(64) NOT NULL,
    material_name VARCHAR(128) NOT NULL,
    spec          VARCHAR(255),
    unit          VARCHAR(16),
    material_type VARCHAR(32),
    supplier      VARCHAR(128),
    stock_qty     DECIMAL(16, 2) DEFAULT 0,
    safety_stock  DECIMAL(16, 2) DEFAULT 0,
    shelf_life    VARCHAR(64),
    status        TINYINT DEFAULT 1,
    create_time   DATETIME,
    CONSTRAINT uk_base_material_code UNIQUE (material_code)
);

CREATE TABLE IF NOT EXISTS base_material_batch (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    batch_no      VARCHAR(64) NOT NULL,
    material_code VARCHAR(64) NOT NULL,
    material_name VARCHAR(128),
    qty           DECIMAL(16, 2),
    supplier      VARCHAR(128),
    receive_time  DATETIME,
    expire_time   DATETIME,
    status        TINYINT DEFAULT 1,
    remark        VARCHAR(255),
    CONSTRAINT uk_mat_batch_no UNIQUE (batch_no)
);
CREATE INDEX IF NOT EXISTS idx_mat_batch_code ON base_material_batch (material_code);

CREATE TABLE IF NOT EXISTS base_product (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_code VARCHAR(64) NOT NULL,
    product_name VARCHAR(128) NOT NULL,
    model        VARCHAR(64),
    pixel        VARCHAR(32),
    tech_level   VARCHAR(16),
    description  VARCHAR(500),
    status       TINYINT DEFAULT 1,
    create_time  DATETIME,
    CONSTRAINT uk_base_product_code UNIQUE (product_code)
);

CREATE TABLE IF NOT EXISTS base_bom (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_code  VARCHAR(64) NOT NULL,
    material_code VARCHAR(64) NOT NULL,
    material_name VARCHAR(128),
    qty_per       DECIMAL(16, 4) NOT NULL DEFAULT 1,
    unit          VARCHAR(16),
    process_code  VARCHAR(32),
    slot_desc     VARCHAR(64),
    CONSTRAINT uk_base_bom UNIQUE (product_code, material_code)
);

CREATE TABLE IF NOT EXISTS base_process (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    process_code    VARCHAR(32) NOT NULL,
    process_name    VARCHAR(64) NOT NULL,
    seq_no          INT NOT NULL,
    stage           VARCHAR(16),
    std_cycle_time  DECIMAL(10, 2),
    device_type     VARCHAR(32),
    need_inspect    TINYINT DEFAULT 0,
    need_device     TINYINT DEFAULT 1,
    time_limit_min  INT,
    description     VARCHAR(500),
    CONSTRAINT uk_base_process_code UNIQUE (process_code)
);

CREATE TABLE IF NOT EXISTS base_product_route (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_code VARCHAR(64) NOT NULL,
    process_code VARCHAR(32) NOT NULL,
    seq_no       INT NOT NULL,
    CONSTRAINT uk_prod_route UNIQUE (product_code, process_code)
);

CREATE TABLE IF NOT EXISTS base_device (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_code        VARCHAR(64) NOT NULL,
    device_name        VARCHAR(128) NOT NULL,
    device_type        VARCHAR(32),
    model              VARCHAR(64),
    line_code          VARCHAR(32),
    station            VARCHAR(64),
    check_cycle_days   INT DEFAULT 1,
    maintain_cycle_days INT DEFAULT 30,
    owner              VARCHAR(64),
    status             VARCHAR(16) DEFAULT 'RUNNING',
    purchase_date      DATE,
    remark             VARCHAR(255),
    CONSTRAINT uk_base_device_code UNIQUE (device_code)
);

CREATE TABLE IF NOT EXISTS base_defect (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    defect_code VARCHAR(32) NOT NULL,
    defect_name VARCHAR(64) NOT NULL,
    process_code VARCHAR(32),
    category    VARCHAR(32),
    level       VARCHAR(16),
    description VARCHAR(255),
    CONSTRAINT uk_base_defect_code UNIQUE (defect_code)
);

CREATE TABLE IF NOT EXISTS base_spc_param (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    param_code   VARCHAR(32) NOT NULL,
    param_name   VARCHAR(64) NOT NULL,
    process_code VARCHAR(32),
    device_type  VARCHAR(32),
    unit         VARCHAR(16),
    target_value DECIMAL(16, 4),
    usl          DECIMAL(16, 4),
    lsl          DECIMAL(16, 4),
    sample_size  INT DEFAULT 5,
    description  VARCHAR(255),
    CONSTRAINT uk_base_spc_param UNIQUE (param_code)
);

-- ---------------------------------------------------------------- 生产执行 --
CREATE TABLE IF NOT EXISTS prod_work_order (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no             VARCHAR(64) NOT NULL,
    product_code      VARCHAR(64) NOT NULL,
    product_name      VARCHAR(128),
    plan_qty          INT NOT NULL DEFAULT 0,
    done_qty          INT DEFAULT 0,
    good_qty          INT DEFAULT 0,
    defect_qty        INT DEFAULT 0,
    scrap_qty         INT DEFAULT 0,
    status            VARCHAR(16) DEFAULT 'CREATED',
    line_code         VARCHAR(32),
    customer          VARCHAR(128),
    priority          VARCHAR(16) DEFAULT 'NORMAL',
    program_version   VARCHAR(64),
    kit_check_result  VARCHAR(16),
    kit_check_time    DATETIME,
    plan_start_time   DATETIME,
    plan_end_time     DATETIME,
    actual_start_time DATETIME,
    actual_end_time   DATETIME,
    created_by        VARCHAR(64),
    remark            VARCHAR(500),
    create_time       DATETIME,
    update_time       DATETIME,
    CONSTRAINT uk_wo_no UNIQUE (wo_no)
);
CREATE INDEX IF NOT EXISTS idx_wo_status ON prod_work_order (status);

-- 换线校验记录（对标 Fusion 防错：料号 + 程序 + 参数三者一致才允许开线）
CREATE TABLE IF NOT EXISTS prod_line_change (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no              VARCHAR(64) NOT NULL,
    line_code          VARCHAR(32),
    last_product_code  VARCHAR(64),
    new_product_code   VARCHAR(64),
    program_version    VARCHAR(64),
    material_check     VARCHAR(16),
    program_check      VARCHAR(16),
    feeder_check       VARCHAR(16),
    result             VARCHAR(16),
    fail_reason        VARCHAR(500),
    cost_minutes       INT,
    operator           VARCHAR(64),
    check_time         DATETIME,
    remark             VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS idx_line_change_wo ON prod_line_change (wo_no);

-- 上料扫码记录（防错拦截留痕）
CREATE TABLE IF NOT EXISTS prod_material_record (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no         VARCHAR(64) NOT NULL,
    sn            VARCHAR(64),
    material_code VARCHAR(64) NOT NULL,
    material_name VARCHAR(128),
    material_batch VARCHAR(64),
    reel_qty      DECIMAL(16, 2),
    used_qty      DECIMAL(16, 2),
    slot_no       VARCHAR(32),
    device_code   VARCHAR(64),
    process_code  VARCHAR(32),
    operator      VARCHAR(64),
    feed_time     DATETIME,
    check_result  VARCHAR(16),
    check_msg     VARCHAR(500),
    remark        VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_mat_record_wo ON prod_material_record (wo_no);
CREATE INDEX IF NOT EXISTS idx_mat_record_batch ON prod_material_record (material_batch);

-- 在制品表：一条记录 = 一个产品二维码，追溯的核心
CREATE TABLE IF NOT EXISTS prod_wip (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    sn                  VARCHAR(64) NOT NULL,
    wo_no               VARCHAR(64) NOT NULL,
    product_code        VARCHAR(64) NOT NULL,
    current_process_code VARCHAR(32),
    current_seq_no      INT,
    next_process_code   VARCHAR(32),
    finish_step         INT DEFAULT 0,
    total_step          INT DEFAULT 0,
    status              VARCHAR(16) DEFAULT 'WAITING',
    line_code           VARCHAR(32),
    hold_flag           TINYINT DEFAULT 0,
    version             INT DEFAULT 0,
    create_time         DATETIME,
    update_time         DATETIME,
    CONSTRAINT uk_prod_wip_sn UNIQUE (sn)
);
CREATE INDEX IF NOT EXISTS idx_wip_wo ON prod_wip (wo_no);
CREATE INDEX IF NOT EXISTS idx_wip_status ON prod_wip (status);

-- 过站记录：唯一键 (sn, process_code) 从数据库层面保证"不能重复过站"
CREATE TABLE IF NOT EXISTS prod_wip_log (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    sn           VARCHAR(64) NOT NULL,
    wo_no        VARCHAR(64) NOT NULL,
    process_code VARCHAR(32) NOT NULL,
    process_name VARCHAR(64),
    seq_no       INT,
    result       VARCHAR(16),
    device_code  VARCHAR(64),
    operator     VARCHAR(64),
    in_time      DATETIME,
    out_time     DATETIME,
    duration_sec INT,
    remark       VARCHAR(500),
    CONSTRAINT uk_wip_log_sn_process UNIQUE (sn, process_code)
);
CREATE INDEX IF NOT EXISTS idx_wip_log_wo ON prod_wip_log (wo_no);

CREATE TABLE IF NOT EXISTS prod_report (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no        VARCHAR(64) NOT NULL,
    product_code VARCHAR(64),
    process_code VARCHAR(32),
    sn           VARCHAR(64),
    report_type  VARCHAR(16),
    good_qty     INT DEFAULT 0,
    defect_qty   INT DEFAULT 0,
    scrap_qty    INT DEFAULT 0,
    operator     VARCHAR(64),
    device_code  VARCHAR(64),
    shift        VARCHAR(16),
    report_time  DATETIME,
    remark       VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_report_wo ON prod_report (wo_no);
CREATE INDEX IF NOT EXISTS idx_report_time ON prod_report (report_time);

-- ---------------------------------------------------------------- 品质管理 --
CREATE TABLE IF NOT EXISTS qc_inspect (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no        VARCHAR(64),
    sn           VARCHAR(64),
    product_code VARCHAR(64),
    process_code VARCHAR(32),
    inspect_type VARCHAR(32),
    device_code  VARCHAR(64),
    sample_qty   INT DEFAULT 0,
    defect_qty   INT DEFAULT 0,
    result       VARCHAR(16),
    defect_code  VARCHAR(32),
    defect_desc  VARCHAR(500),
    data_json    VARCHAR(2000),
    inspector    VARCHAR(64),
    inspect_time DATETIME,
    remark       VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS idx_inspect_sn ON qc_inspect (sn);
CREATE INDEX IF NOT EXISTS idx_inspect_wo ON qc_inspect (wo_no);

CREATE TABLE IF NOT EXISTS qc_defect (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    defect_no     VARCHAR(64) NOT NULL,
    wo_no         VARCHAR(64),
    sn            VARCHAR(64),
    product_code  VARCHAR(64),
    process_code  VARCHAR(32),
    device_code   VARCHAR(64),
    defect_code   VARCHAR(32),
    defect_name   VARCHAR(64),
    defect_qty    INT DEFAULT 1,
    defect_desc   VARCHAR(500),
    image_url     VARCHAR(500),
    discoverer    VARCHAR(64),
    discover_time DATETIME,
    handle_status VARCHAR(16) DEFAULT 'OPEN',
    handle_type   VARCHAR(16),
    root_cause    VARCHAR(500),
    why1          VARCHAR(500),
    why2          VARCHAR(500),
    why3          VARCHAR(500),
    why4          VARCHAR(500),
    why5          VARCHAR(500),
    countermeasure VARCHAR(500),
    owner         VARCHAR(64),
    due_date      DATETIME,
    verify_result VARCHAR(500),
    close_time    DATETIME,
    cost_minutes  INT,
    CONSTRAINT uk_qc_defect_no UNIQUE (defect_no)
);
CREATE INDEX IF NOT EXISTS idx_defect_wo ON qc_defect (wo_no);
CREATE INDEX IF NOT EXISTS idx_defect_status ON qc_defect (handle_status);

CREATE TABLE IF NOT EXISTS qc_spc_data (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    wo_no        VARCHAR(64),
    sn           VARCHAR(64),
    process_code VARCHAR(32),
    device_code  VARCHAR(64),
    param_code   VARCHAR(32),
    param_name   VARCHAR(64),
    param_value  DECIMAL(16, 4),
    target_value DECIMAL(16, 4),
    usl          DECIMAL(16, 4),
    lsl          DECIMAL(16, 4),
    data_source  VARCHAR(16) DEFAULT 'MANUAL',
    sample_time  DATETIME,
    operator     VARCHAR(64),
    remark       VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_spc_param_time ON qc_spc_data (param_code, sample_time);
CREATE INDEX IF NOT EXISTS idx_spc_wo ON qc_spc_data (wo_no);

-- ---------------------------------------------------------------- 设备管理 --
CREATE TABLE IF NOT EXISTS device_check (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_code  VARCHAR(64) NOT NULL,
    device_name  VARCHAR(128),
    check_type   VARCHAR(16),
    plan_date    DATE,
    check_date   DATETIME,
    check_items  VARCHAR(2000),
    result       VARCHAR(16),
    abnormal_desc VARCHAR(500),
    checker      VARCHAR(64),
    status       VARCHAR(16) DEFAULT 'TODO',
    remark       VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_check_device_date ON device_check (device_code, plan_date);

CREATE TABLE IF NOT EXISTS device_maintain (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_code   VARCHAR(64) NOT NULL,
    device_name   VARCHAR(128),
    maintain_type VARCHAR(16),
    plan_date     DATE,
    actual_date   DATETIME,
    items         VARCHAR(1000),
    maintainer    VARCHAR(64),
    status        VARCHAR(16) DEFAULT 'TODO',
    cost          DECIMAL(16, 2),
    remark        VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS idx_maintain_device ON device_maintain (device_code, plan_date);

CREATE TABLE IF NOT EXISTS device_fault (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    fault_no     VARCHAR(64),
    device_code  VARCHAR(64) NOT NULL,
    device_name  VARCHAR(128),
    fault_type   VARCHAR(32),
    fault_level  VARCHAR(16),
    fault_desc   VARCHAR(500),
    fault_time   DATETIME,
    reporter     VARCHAR(64),
    engineer     VARCHAR(64),
    handle_desc  VARCHAR(500),
    recover_time DATETIME,
    down_minutes INT,
    status       VARCHAR(16) DEFAULT 'OPEN',
    remark       VARCHAR(255)
);
CREATE INDEX IF NOT EXISTS idx_fault_device ON device_fault (device_code, fault_time);

CREATE TABLE IF NOT EXISTS device_oee (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_code      VARCHAR(64) NOT NULL,
    device_name      VARCHAR(128),
    stat_date        DATE NOT NULL,
    shift            VARCHAR(16),
    plan_minutes     INT DEFAULT 0,
    run_minutes      INT DEFAULT 0,
    down_minutes     INT DEFAULT 0,
    ideal_cycle_time DECIMAL(10, 4),
    total_qty        INT DEFAULT 0,
    good_qty         INT DEFAULT 0,
    availability     DECIMAL(8, 4),
    performance      DECIMAL(8, 4),
    quality          DECIMAL(8, 4),
    oee              DECIMAL(8, 4),
    remark           VARCHAR(255),
    CONSTRAINT uk_oee_device_date_shift UNIQUE (device_code, stat_date, shift)
);

-- ---------------------------------------------------------------- 5S 整改 --
CREATE TABLE IF NOT EXISTS fives_issue (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    issue_no     VARCHAR(64) NOT NULL,
    area         VARCHAR(64),
    line_code    VARCHAR(32),
    issue_type   VARCHAR(32),
    description  VARCHAR(500),
    image_url    VARCHAR(500),
    reporter     VARCHAR(64),
    report_time  DATETIME,
    owner        VARCHAR(64),
    due_date     DATETIME,
    status       VARCHAR(16) DEFAULT 'REPORTED',
    fix_desc     VARCHAR(500),
    fix_image_url VARCHAR(500),
    fix_time     DATETIME,
    auditor      VARCHAR(64),
    audit_time   DATETIME,
    audit_result VARCHAR(16),
    audit_remark VARCHAR(500),
    score        INT,
    overdue_flag TINYINT DEFAULT 0,
    CONSTRAINT uk_fives_issue_no UNIQUE (issue_no)
);
CREATE INDEX IF NOT EXISTS idx_fives_status ON fives_issue (status);

-- ---------------------------------------------------------------- 告警中心 --
CREATE TABLE IF NOT EXISTS sys_alarm (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    alarm_type     VARCHAR(32),
    alarm_level    VARCHAR(16),
    title          VARCHAR(128),
    content        VARCHAR(500),
    biz_type       VARCHAR(32),
    biz_no         VARCHAR(64),
    receiver_role  VARCHAR(64),
    status         VARCHAR(16) DEFAULT 'UNREAD',
    create_time    DATETIME,
    handle_by      VARCHAR(64),
    handle_time    DATETIME,
    handle_remark  VARCHAR(500)
);
CREATE INDEX IF NOT EXISTS idx_alarm_status ON sys_alarm (status, create_time);

-- ------------------------------------------------------- AI 助手模型配置 --
-- 支持多家 OpenAI 兼容协议的大模型服务；api_key 留空时按
-- "配置文件 -> 密钥文件 -> 环境变量" 的顺序解析，避免把密钥写进代码库。
CREATE TABLE IF NOT EXISTS sys_ai_provider (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    provider_code VARCHAR(32)  NOT NULL,
    provider_name VARCHAR(64)  NOT NULL,
    vendor        VARCHAR(64),
    base_url      VARCHAR(255) NOT NULL,
    chat_path     VARCHAR(128) DEFAULT '/chat/completions',
    api_key       VARCHAR(255),
    models        VARCHAR(500),
    default_model VARCHAR(64),
    free_flag     TINYINT DEFAULT 0,
    need_key      TINYINT DEFAULT 1,
    local_flag    TINYINT DEFAULT 0,
    enabled       TINYINT DEFAULT 1,
    sort_no       INT DEFAULT 0,
    remark        VARCHAR(500),
    CONSTRAINT uk_ai_provider_code UNIQUE (provider_code)
);

-- ------------------------------------------------------------ 智能体审计 --
-- 每一次能力调用（放行 / 拦截 / 待确认 / 确认执行）都留一条，用于"回答有据可查"。
CREATE TABLE IF NOT EXISTS ai_tool_audit (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    trace_id         VARCHAR(40),
    entry            VARCHAR(20),
    username         VARCHAR(64),
    real_name        VARCHAR(64),
    role_code        VARCHAR(32),
    question         VARCHAR(500),
    capability       VARCHAR(64),
    capability_label VARCHAR(64),
    level_code       VARCHAR(8),
    arguments        VARCHAR(1000),
    allowed          TINYINT DEFAULT 1,
    confirm_required TINYINT DEFAULT 0,
    confirmed        TINYINT DEFAULT 0,
    deny_reason      VARCHAR(300),
    success          TINYINT DEFAULT 1,
    result_rows      INT,
    grounded         TINYINT,
    cost_ms          INT,
    create_time      DATETIME
);
