# Third-Party Notices — line-mes

本文件所列第三方组件均由构建工具（Maven）从公共仓库按其原始许可证解析，并非本仓库以 MIT 重新授权的原创代码。各组件版权归其各自作者所有。仓库不复制、修改或重新分发这些组件的源码；构建或分发可执行 JAR 时，JAR 会包含下表依赖的二进制文件，发布者须同时遵守相应许可证。

本通知覆盖直接依赖与主要传递依赖；具体版本以 `pom.xml`、Spring Boot 3.2.5 BOM 及实际 Maven 依赖解析结果为准。许可证全文与版权声明可在各项目仓库或 Maven Central 对应制品中获取。

## 直接依赖

| 组件（groupId:artifactId） | 版本 | 许可证 | 项目/许可信息 |
| --- | --- | --- | --- |
| Spring Boot Starters（web、validation、aop、test）及 Spring Boot 自动配置/测试支持 | 3.2.5 | Apache License 2.0 | https://github.com/spring-projects/spring-boot |
| MyBatis-Plus Spring Boot 3 Starter (`com.baomidou:mybatis-plus-spring-boot3-starter`) | 3.5.5 | Apache License 2.0 | https://github.com/baomidou/mybatis-plus |
| MySQL Connector/J (`com.mysql:mysql-connector-j`) | Spring Boot BOM 管理 | GNU GPL v2 with Universal FOSS Exception | https://github.com/mysql/mysql-connector-j ；许可与 FOSS Exception：https://www.mysql.com/about/legal/licensing/foss-exception/ |
| H2 Database Engine (`com.h2database:h2`) | Spring Boot BOM 管理 | MPL 2.0 或 EPL 1.0（双许可） | https://h2database.com/html/license.html |
| JJWT (`io.jsonwebtoken:jjwt-api`, `jjwt-impl`, `jjwt-jackson`) | 0.12.3 | Apache License 2.0 | https://github.com/jwtk/jjwt |
| Project Lombok (`org.projectlombok:lombok`) | 1.18.48 | MIT | https://github.com/projectlombok/lombok |

## 主要传递依赖（由 Spring Boot / MyBatis-Plus 引入）

| 组件 | 许可证 | 说明 |
| --- | --- | --- |
| Spring Framework（核心、Web、MVC、AOP、JDBC、事务等） | Apache License 2.0 | Spring Boot 的底层框架 |
| HikariCP | Apache License 2.0 | JDBC 连接池 |
| Apache Tomcat Embed 系列 | Apache License 2.0 | 内嵌 Servlet 容器与 WebSocket 支持 |
| Jackson（databind、core、annotations、datatype 等） | Apache License 2.0 | JSON 序列化 |
| Logback (`ch.qos.logback`) | EPL 1.0 或 LGPL 2.1（双许可） | 日志实现；项目按 EPL 1.0 使用 |
| SLF4J (`org.slf4j`) | MIT | 日志门面 |
| Log4j-to-SLF4j / Log4j API | Apache License 2.0 | SLF4J 桥接 |
| MyBatis 与 MyBatis-Spring | Apache License 2.0 | MyBatis-Plus 的底层依赖 |
| JSQLParser (`com.github.jsqlparser:jsqlparser`) | Apache License 2.0 或 LGPL 2.1（双许可） | MyBatis-Plus 分页等功能的 SQL 解析依赖 |
| Hibernate Validator / Jakarta Bean Validation | Apache License 2.0 | 请求参数校验，经 Spring Boot starter-validation 引入 |
| AspectJ Weaver | EPL 2.0 | Spring AOP 支持，经 starter-aop 引入 |
| SnakeYAML | Apache License 2.0 | YAML 配置解析 |
| JUnit Jupiter / JUnit Platform | EPL 2.0 | 测试期依赖 |
| AssertJ | Apache License 2.0 | 测试期断言库 |
| Mockito | MIT | 测试期 Mock 框架 |
| Hamcrest、JSONassert、XMLUnit、JSONassert 等测试辅助库 | BSD 风格或 Apache License 2.0（以各组件 POM 为准） | 仅测试期依赖 |

## 许可证义务提示

- **Apache License 2.0**：保留版权、许可与 NOTICE（如有）；再分发衍生作品时标明修改并附许可证副本。
- **MIT**：保留版权与许可声明。
- **H2（MPL 2.0 / EPL 1.0）**：未修改使用时遵守相应许可证；如修改 H2 源码并分发，须遵守其源码公开等条款。
- **MySQL Connector/J（GPL v2 + Universal FOSS Exception）**：该连接器保持原许可证；分发包含它的二进制 JAR 时需提供对应许可证文本并履行 GPL v2 源码可获取等义务，FOSS Exception 的具体适用条件以其原文为准。也可在自行部署时移除 MySQL 依赖或从 MySQL 官方渠道单独获取连接器。
- **Logback（EPL 1.0 / LGPL 2.1）**：项目未修改 Logback，按 EPL 1.0 使用；再分发时保留其许可声明。
- **AspectJ Weaver（EPL 2.0）**、**JUnit（EPL 2.0）**：保留版权与许可声明。

## 构建期工具

构建使用 Apache Maven 及 Maven 插件（包括 maven-compiler-plugin、maven-surefire-plugin、maven-resources-plugin、maven-jar-plugin、spring-boot-maven-plugin 等），它们通常采用 Apache License 2.0，仅作为构建工具使用，其许可证以各插件 POM 为准。

若计划公开分发打包后的 JAR，请以 `mvn dependency:tree` 与各依赖内 `META-INF/LICENSE`、`META-INF/NOTICE` 为准复核完整的传递依赖及版本，并将本通知与相应许可文本随分发物一并提供。
