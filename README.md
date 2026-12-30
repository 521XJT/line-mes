# line-mes

COB/SMT 摄像头模组产线数字化管控系统的后端与原生前端演示仓库。项目将工单、WIP、物料防错、质量、设备、5S、告警、报表、追溯与 AI 助手放在同一个 Spring Boot 应用中，适合作为中小型产线 MES 设计与实现的学习参考。

> 这是源码演示项目，不是经过生产环境认证的 MES 产品。演示账号、默认 JWT 密钥和本地 H2 文件库均只用于本地体验。

## 技术栈与仓库范围

- **后端**：Java 21、Spring Boot 3.2.5、MyBatis-Plus 3.5.5、JJWT 0.12.3、H2 / MySQL、Lombok。
- **前端**：位于 `src/main/resources/static/` 的原生 HTML/CSS/JavaScript 单页界面，无独立 Node 构建步骤。
- **测试**：JUnit 5、AssertJ（通过 `spring-boot-starter-test`）。
- **纳入版本库的源码**：`pom.xml`、`src/`、`start.bat`、`start.ps1`、`.gitignore`、本说明与许可证文件。
- **有意排除**：`target/`、运行生成的 H2 数据库文件、上传文件、日志、IDE 内部产物、密钥文件、原始交付/答辩资料，以及非源码的辅助工具目录。原始目录中的真实配置、数据库、日志或个人材料没有复制到本仓库。

## 功能范围（以源码为准）

`src/main/java/com/qtech/mes/` 中的控制器与业务模块覆盖：

| 模块 | 已实现的内容 |
| --- | --- |
| 账号与权限 | 用户名密码登录、JWT 会话、基于角色的接口权限；支持管理员维护用户与基础数据 |
| 工单与生产 | 工单管理、工单下达/报工等生产流程、基础数据维护 |
| WIP 与追溯 | 在制品记录、过站与防跳站校验、序列号生产履历追溯 |
| 物料防错 | 上料、换线防错与物料批次记录 |
| 质量管理 | 检验记录、缺陷/不良记录与 SPC 查询接口 |
| 设备管理 | 设备台账、点检、OEE 相关统计、设备健康风险评分 |
| 5S 与告警 | 5S 检查记录、设备/质量等告警查询 |
| 报表看板 | 首页及 `/api/report/dashboard` 等看板接口，提供 KPI、告警、趋势、帕累托与设备状态等数据 |
| AI 助手 | `/api/ai/config` 能力列表、`/api/ai/chat` 对话；默认本地知识/工具模式无需外部密钥，可选 OpenAI 兼容在线提供方，包含工具调用、角色能力与审计信息 |
| 演示与运维辅助 | 首次启动建表/写入演示数据、日志查询、少量模拟操作接口 |

界面入口为 `http://localhost:8099/`（端口可在 `application.yml` 或启动参数中修改）。本次发布验证覆盖单元测试、打包，以及登录/看板/AI 配置/离线 AI 对话的接口冒烟；没有逐项验证全部页面、全部角色权限组合或所有业务流程。

## 演示数据与安全配置

- `DataSeeder` 在开发环境首次启动时生成**合成演示数据**。用户名、姓名、工号、手机占位（`DEMO-0001` 至 `DEMO-0006`）及产线记录均为虚构样例，不代表真实人员或生产数据。
- 演示账号共用弱密码 `123456`，仅用于本地启动后体验：

| 账号 | 角色 | 合成姓名 |
| --- | --- | --- |
| `admin` | 系统管理员 | 张工 |
| `lead01` | 班组长 | 李班长 |
| `op01` / `op02` | 操作员 | 王小丽 / 陈明 |
| `qc01` | 质检员 | 刘质检 |
| `eq01` | 设备工程师 | 赵工 |

- `application.yml` 中的 `mes.jwt.secret` 是公开的本地演示默认值，可通过环境变量 `MES_JWT_SECRET` 覆盖。**在共享网络或任何非本地环境部署前必须改为独立随机密钥**，并更换演示密码。
- 默认开发配置使用 H2 文件库 `./data/line-mes`，运行生成在 `data/`（已忽略，不应提交），且开启 `/h2-console` 便于本地排查。不要将带真实数据的 H2 文件、日志或密钥带入版本库。
- `src/main/resources/application-dev.yml` 中 H2 账号 `sa` 无密码；仅建议在隔离的本地环境使用。
- AI 在线密钥不应写入版本库。可通过管理员界面的助手设置写入数据库，或使用环境变量（例如 `DEEPSEEK_API_KEY`），或在本地被 `.gitignore` 忽略的 `config/ai-secrets.properties` 中配置；仓库不包含任何真实密钥。

## 运行

环境要求：JDK 21 或更高版本（本次验证使用 JDK 25.0.5）、Maven 3.9+（本次使用 3.10.3）。首次构建需从 Maven Central 下载依赖。

```powershell
# 在仓库根目录执行
mvn -B -ntp test
mvn -B -ntp package
java -jar target/line-mes.jar
# 浏览器打开 http://localhost:8099/
```

Windows 用户也可运行 `.\start.ps1`（PowerShell）或 `start.bat` 自动按需打包并启动。注意：脚本只用于本地 demo；若已有同名旧进程占用端口，请先自行确认并停止。

首次启动时，Tomcat 会先开始监听，演示数据初始化随后完成；请等待日志出现「演示数据初始化完成」后再登录。若过早请求登录会返回账号不存在。

### 使用内存 H2 的无残留冒烟方式

```powershell
java -jar target/line-mes.jar --server.port=18099 --spring.datasource.url="jdbc:h2:mem:linemes;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1"
```

随后登录并调用只读接口（示例使用 curl）：

```bash
TOKEN=$(curl -s -X POST http://localhost:18099/api/auth/login -H "Content-Type: application/json" -d '{"username":"admin","password":"123456"}' | jq -r '.data.token')
curl -s http://localhost:18099/api/report/dashboard -H "Authorization: Bearer $TOKEN"
curl -s http://localhost:18099/api/ai/config -H "Authorization: Bearer $TOKEN"
curl -s -X POST http://localhost:18099/api/ai/chat -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"message":"今天哪台设备OEE最低？"}'
```

接口统一返回 `{code, msg, data}`，登录后 JWT 位于 `data.token`；本次验证中登录接口返回 `code=200`、用户 `admin`、角色 `ADMIN`。上述 Bash 片段需要 `curl` 与 `jq`（例如在 Git Bash 中执行）。

## 本次验证结果

在独立 staging 副本中进行（2026-12-30）：

- `mvn -B -ntp test`：`BUILD SUCCESS`，`Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（`AiCapabilityRegistryTest` 4 项、`RiskScorerTest` 7 项）。
- `mvn -B -ntp package`：`BUILD SUCCESS`，产出 `target/line-mes.jar`，11 项测试通过。
- 以内存 H2 启动后冒烟：管理员登录成功；`GET /api/report/dashboard` 返回包含 `kpi`、`alarms`、`board`、`trend`、`pareto`、`deviceStatus`、`oeeTrend` 的 200 响应；`GET /api/ai/config` 返回 200；离线调用 `POST /api/ai/chat`（询问当日 OEE 最低设备）返回 200，含 `reply` 且标记 `offline`，回复长度 81 字符。验证进程随后已停止。

## 未验证事项与限制

- **MySQL 运行路径未验证**：`application-mysql.yml` 仅保留通过 `MES_MYSQL_URL`、`MES_MYSQL_USERNAME`、`MES_MYSQL_PASSWORD` 注入连接的安全占位；仓库没有生产/MySQL 建表脚本，SQL 初始化设置为 `never`。若要使用 MySQL，需自行创建与 `src/main/resources/db/schema-h2.sql` 对应的结构，并调整 H2 方言相关 SQL；本次没有 MySQL 实例可测。
- **在线 AI 提供方未验证**：默认离线知识/工具模式已冒烟；真实在线模型的鉴权、计费、可用性与回答质量取决于使用者的密钥和服务，仓库不提供密钥。
- **前端未做自动化浏览器 E2E**：只确认静态资源被打包及后端接口可访问，未验证各浏览器下的完整交互。
- **业务与性能**：单元测试只有 11 项，不能代表完整业务覆盖；未做并发、压力、安全渗透或真实产线数据验证。
- **非生产就绪**：包括 CORS 默认允许全部来源、演示 JWT、弱口令、开发模式 H2 控制台等均面向本地演示，不应直接暴露到公网。源码中的演示口令采用加盐 SHA-256 摘要而非专用口令哈希算法（如 Argon2/bcrypt），若用于真实系统应替换认证与口令存储方案并做安全审计。

## 构建环境说明

`pom.xml` 仅将 Lombok 从原构建使用的 1.18.32 提升至 1.18.48，以兼容验证环境中的 JDK 25；`java.version` 仍为 21。其他依赖版本沿用 Spring Boot 3.2.5 的版本管理。原始交付中的 Maven 目标目录与旧 README 未复制。

## 许可证与第三方组件

- 本项目原创部分采用 [MIT License](LICENSE)，Copyright 2026 Xiaoxie。
- 第三方依赖保留各自许可证，详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。发布二进制包或对外服务时，请按通知文件中的许可证要求履行义务。
