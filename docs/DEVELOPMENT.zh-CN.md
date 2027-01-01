# 开发与扩展指南

[English](DEVELOPMENT.md) | [简体中文](DEVELOPMENT.zh-CN.md)

*本文档以英文版为主版，中文内容与之等价。*

本指南说明如何**在本仓库中开发、并把本仓库作为业务项目的基础框架进行扩展**：哪些模块承载业务代码、支持的三种扩展方式、分层与配置及自动装配约定，以及构建、测试与发布流程。

面向两类读者：在本仓库中新增能力的开发者，以及基于本仓库创建新服务的开发者。默认环境为 JDK 17，并使用仓库自带的 Maven Wrapper（`./mvnw`，PowerShell 下为 `.\mvnw.cmd`；Maven 3.9.9，无需本机安装 Maven）。

配套文档：[ARCHITECTURE.md](ARCHITECTURE.md) 说明框架的能力与内部扩展点；[SECURITY.md](SECURITY.md) 列出自带的安全默认值与使用方必须自行处理的事项；[ROADMAP.md](ROADMAP.md) 跟踪剩余改进。本文档只关注**开发流程**。

## 1. 仓库定位与模块地图

| 路径 | artifactId | 定位 | 允许写业务代码？ |
| --- | --- | --- | --- |
| `framework-core` | `framework-core` | 纯 Java 工具集，不依赖 Spring | 否 |
| `framework-spring-boot-starter` | `framework-spring-boot-starter` | 自动装配与 Spring 组件 | 否 |
| `framework-test` | `framework-test` | 测试支持，以 `test` 作用域引入 | 否 |
| `application` | `project-application` | 生产形态的业务应用骨架 | 是 —— 主战场 |
| `modules/*` | 每模块一个 | 可选的、可复用的业务模块 | 是 |
| `examples/demo-app` | `framework-example` | 可运行示例，同时是脚手架模板 | 仅作为模板 |
| `scripts` | — | 脚手架与校验脚本 | 否 |
| `docs` | — | 文档 | 否 |

依赖方向是单向的，属于评审规则，而不是 Maven 强制约束：

```text
framework-core
   ^
   | （工具集）
framework-spring-boot-starter
   ^                                   ^
   | （starter + 自动装配）              | （starter）
application                      modules/<业务模块>
```

- `framework-core`、`framework-spring-boot-starter`、`framework-test` 是**基础库**：绝不允许依赖 `application`、`modules/*` 或 `examples/demo-app`。
- `modules/*` 依赖 `framework-spring-boot-starter`（因而间接依赖 `framework-core`），不得依赖 `application`。
- `application` 是终端产物：没有模块依赖它；它可按需依赖任意 `modules/*`。
- 业务代码不进入任何 `framework-*` 模块。若某个工具看起来带业务语义，应放在 `application` 或某个 `modules/*` 中。

### 1.1 `application` 与 `modules/*`、`examples/demo-app` 的差异

| 维度 | `application` | `modules/*` | `examples/demo-app` |
| --- | --- | --- | --- |
| 是什么 | 一个可部署的 Spring Boot 应用 | 承载一项业务能力的 jar 库 | 可运行示例，同时是脚手架模板 |
| 启动类 | `com.hpny.app.Application`（`@SpringBootApplication`） | 由 `scripts/new-module.ps1` 生成，供将来独立部署或改造 | `com.hpny.framework.example.DemoApplication` |
| 组件扫描 | 只覆盖 `com.hpny.app.**` | 不被应用扫描（基础包不同） | 只覆盖自身包 |
| Bean 如何可见 | 组件扫描 | 自身的自动装配（第 5 节）或显式 `@Import` | 组件扫描 |
| 打包形态 | 可执行 jar（`spring-boot-maven-plugin`） | 普通 jar（通常） | 可执行 jar |
| 被其它应用复用 | 否 | 是 | 否 |
| 是否需要替换为真实代码 | 是，这就是主要工作 | 是，按模块替换 | 仅用于保持示例准确 |

扫描边界是最关键的推论：`application` 只扫描 `com.hpny.app`，因此位于 `framework-*` 或 `modules/*` 中的类**只能**通过自动装配（`META-INF/spring/...AutoConfiguration.imports`，第 5 节）或显式 `@ComponentScan` / `@Import` 被加载。把 Controller 放进模块包而没有任何装配声明，它不会生效，也不会报错。

## 2. 选择扩展方式

| 场景 | 方式 | 成本 |
| --- | --- | --- |
| 功能只服务于你已部署的应用，其它方不需要 | 2.1 —— 在 `application` 内加包 | 最低：不改 POM、不写自动装配 |
| 能力被两个及以上应用共用，需要单独版本化，或属于团队边界 | 2.2 —— 新增 Maven 模块 | 中：新增模块、根 POM 条目、自动装配、覆盖率条目 |
| 需要独立仓库、独立团队或独立发布节奏 | 2.3 —— 生成独立项目 | 最高：独立仓库、流水线与框架版本升级 |

拿不准时先用 2.1：日后把包迁入新模块是机械操作，把模块拆回应用则相反。

### 2.1 在 `application` 内加包（默认方式）

适用于代码只被一个应用使用、且不需要独立发布的情况。

1. 在 `com.hpny.app` 下按第 3 节的分层创建业务包，例如 `com.hpny.app.order`，内含 `web` / `service` / `service.impl` / `repository` / `repository.impl` / `model`。
2. 添加 DTO（请求与视图）、返回 `ApiResponse<T>` 的 Controller、Service 接口与实现、Repository 接口与实现。
3. 若该功能需要自有错误码，新增实现 `ErrorCode` 的业务枚举（使用 `2xxxx` 号段）。
4. 在代码旁添加测试：端点用 `@SpringBootTest` + MockMvc，服务逻辑用普通 JUnit。
5. 验证：`.\mvnw.cmd -pl application -am test`。

除此之外无需任何改动：不新增 POM 条目、不写自动装配、不改根 POM。

### 2.2 新增 Maven 模块（`scripts/new-module.ps1`）

适用于能力需要复用、需要独立版本或部署，或属于不同团队的情形。

1. 在仓库根目录运行脚手架：

   ```powershell
   .\scripts\new-module.ps1 `
     -ArtifactId order-module `
     -PackageName com.hpny.module.order `
     -Description "Order business module"
   ```

   参数说明：`-ArtifactId` 与 `-PackageName` 必填。`-ModuleDirectory` 默认 `modules/<artifactId>`，且必须位于仓库根目录内。`-Description` 可选。`-RegisterModule` 默认 `$true`，接受 `true/false`、`$true/$false`、`1/0`（脚本自行解析，故 `powershell -File ... -RegisterModule false` 也可用），关闭写作 `-RegisterModule:$false` 或 `-RegisterModule false`。`-FrameworkVersion` 只是**提示值**：父坐标与版本实际从根 POM 读取，不一致时仅告警并采用根 POM 版本。`-ArtifactId` 必须匹配 `^[a-z][a-z0-9-]*$`，`-PackageName` 必须是小写点分包名——与 `scripts/new-project.ps1` 的校验规则一致。`-HostPackage`（默认 `com.hpny.app`）只影响生成 README 中的组件扫描提示。加 `-WhatIf` 只打印计划，不写入任何文件。
2. 脚本生成 `modules/order-module/`，包含：
   - `pom.xml`：parent 坐标从根 POM 读取（当前为 `com.hpny:project-framework`，复制改名后仍可用），`relativePath` 按目录深度计算；依赖 `framework-spring-boot-starter`、Web / Validation / AOP starter、`framework-test` 与 `spring-boot-starter-test`（`test` 作用域），并声明 `spring-boot-maven-plugin`；
   - `src/main/java/<包路径>/OrderModuleApplication.java`：一个 `@SpringBootApplication` 类，便于将来独立部署或改造为库模块；
   - `src/main/resources/application.yml`：端口与应用名；
   - `README.md`：如何在根 POM 注册、`application` 如何依赖它。
3. 当 `-RegisterModule` 开启（默认）时，脚本在根 POM 的 `<modules>` 中、`</modules>` 之前插入 `<module>` 条目，并在其上方写入注明模块名的注释；已注册过时跳过（幂等）。整个过程是事务式的：任一步失败都会把 `pom.xml` 还原为原始字节、删除本次已生成的文件并抛出错误。用 `git diff pom.xml` 检查结果；若希望自己注册，传 `-RegisterModule:$false`。
4. 在使用方（通常是 `application/pom.xml`）声明依赖。根 POM 不会自动为业务模块添加 `dependencyManagement` 条目，因此按生成模块 `README.md` 的写法显式写出版本号：

   ```xml
   <dependency>
       <groupId>com.hpny</groupId>
       <artifactId>order-module</artifactId>
       <version>${project.version}</version>
   </dependency>
   ```

   若多个模块都会依赖它，可把 `com.hpny:order-module:${project.version}` 加入根 POM 的 `dependencyManagement`（第 6 节），此处即可省略 `<version>`。
5. 让 Bean 被发现：模块位于 `application` 的组件扫描范围之外，因此有两种做法——通过 `META-INF/spring/...AutoConfiguration.imports` 自动装配（第 5 节，可复用库模块推荐），或显式写 `@SpringBootApplication(scanBasePackages = {"com.hpny.app", "com.hpny.module.order"})`。若模块只作为库使用，请删除生成的 `OrderModuleApplication` 类与 `application.yml`，并在 `spring-boot-maven-plugin` 中设置 `skip`——否则宿主上下文会出现第二个 `@SpringBootConfiguration`，Spring Boot 测试可能失败。
6. 若模块需要纳入覆盖率门禁，把它加入 `scripts/verify-coverage.sh` 的 `MODULES` 数组（第 7 节）。

注册完成后，根 POM 的 `<modules>` 形如（具体位置不影响构建——Maven 会按依赖关系排序 reactor——但建议保持稳定便于阅读）：

```xml
<modules>
    <module>framework-core</module>
    <module>framework-spring-boot-starter</module>
    <module>framework-test</module>
    <!-- 业务应用骨架：唯一需要部署的模块，排在示例之前 -->
    <module>application</module>
    <module>examples/demo-app</module>
    <!-- 业务模块：可选，由 scripts/new-module.ps1 -RegisterModule 追加；位置不影响构建顺序 -->
    <module>modules/order-module</module>
</modules>
```

`application` 必须先注册为 `<module>` 才能从根构建；它同时以 `com.hpny:project-application:${project.version}` 登记在根 POM 的 `dependencyManagement` 中。

### 2.3 生成独立项目（`scripts/new-project.ps1`）

适用于新服务位于独立仓库，或框架仅作为依赖被消费、而不在本仓库内开发的情形。

1. 先安装框架一次，使生成项目能够解析到它：`.\mvnw.cmd clean install`（框架 jar 进入本地 Maven 仓库）。
2. 生成项目（完整示例见 [README.md](../README.md) 第 3 节）：

   ```powershell
   .\scripts\new-project.ps1 `
     -ArtifactId order-service `
     -PackageName com.example.orders `
     -GroupId com.example `
     -TargetDirectory ..\order-service
   ```

3. 脚本复制 `examples/demo-app`，重写包路径、启动类名（`DemoApplication` 变为 `OrderServiceApplication`）与应用名，并用 `scripts/templates/pom.xml.tpl` 生成独立 `pom.xml`（parent 为 `spring-boot-starter-parent` 3.5.16，含 `framework.version` 属性，已预置 MapStruct 1.6.3 与 Lombok）。
4. 删除示例端点与测试，再按第 3 节分层开发。

生成的项目完全独立：升级框架只需在该项目修改 `framework.version`，无需触碰框架源码。运行期与框架仓库不共享任何内容，只依赖已安装的 jar。

生成的项目**不包含** Maven Wrapper（未从本仓库复制），因此需要本机安装 Maven 3.9+；其生成的 `README.md` 已写明这一点。相对地，本仓库内所有模块都使用自带的 `./mvnw`。

### 2.4 三种方式对比

| | 2.1 `application` 内加包 | 2.2 Maven 模块 | 2.3 独立项目 |
| --- | --- | --- | --- |
| 与其它应用共享代码 | 否 | 是 | 否（复制模板） |
| 独立发布 | 否 | 是 | 是 |
| 新增产物 / 仓库 | 否 | 产物，同一仓库 | 新仓库 |
| 改动根 POM | 否 | 是（`<module>` + `dependencyManagement`） | 否 |
| 需要自动装配 | 否 | 通常需要 | 否（组件扫描） |
| 后续拆分为微服务的路径 | 自然 | 自然 | 不适用 |

## 3. 分层与命名约定

`application` 自带一套可直接运行、由你替换为真实业务代码的骨架：

```text
application/src/main/java/com/hpny/app
├── Application.java                    # @SpringBootApplication，只扫描 com.hpny.app
├── model/                              # 领域模型，例如 Example
├── mapper/                             # MapStruct 映射，例如 ExampleMapper（DTO <-> model）
├── repository/                         # 持久化接口
│   ├── ExampleRepository.java
│   └── impl/InMemoryExampleRepository.java   # 示例实现，替换为真实实现
├── service/                            # 业务接口
│   ├── ExampleService.java
│   └── impl/ExampleServiceImpl.java
└── web/                                # Controller 及其 DTO
    ├── ExampleController.java          # 示例 CRUD：ApiResponse + @Valid + @ApiLog
    ├── ExampleRequest.java             # 入参 DTO（Jakarta Validation）
    ├── ExampleView.java                # 响应 DTO
    └── SystemController.java           # GET /api/v1/system/info
```

自带示例（`Example`）使用内存仓储：不需要 Redis、数据库或 Docker，重启后数据清空。建议从它提供的两个端点起步——`/api/v1/examples`（分页 CRUD）与 `/api/v1/system/info`（应用名、版本、当前 profile）——并替换示例代码。骨架刻意不包含 `config` 包：仅当应用需要自有 `@Configuration` 时再创建，因为框架能力由自动装配提供。

| 分层 | 命名 | 职责 | 规则 |
| --- | --- | --- | --- |
| `web` | `XxxController`、`XxxRequest`、`XxxView`、`XxxErrorCode` | HTTP 边界 | 返回 `ApiResponse<T>`；请求体加 `@Valid`；类或方法上加 `@ApiLog`；不做事务、不写业务逻辑 |
| `service` | `XxxService` + `impl/XxxServiceImpl` | 业务规则 | 接口在 `service`，实现在 `service.impl`；`@Transactional` 属于这一层；用 MapStruct 完成 DTO 映射 |
| `repository` | `XxxRepository` + `impl/XxxRepositoryImpl` | 持久化 | 签名中不出现 web / service 类型；数据访问可用 Spring Data、MyBatis、`JdbcTemplate` 或内存实现 |
| `mapper` | `XxxMapper` | DTO <-> model 映射 | MapStruct `@Mapper(componentModel = "spring")`；不要把 `password`、`token` 等仅入参字段映射进响应 |
| `model` | `Xxx`、`XxxView`、`XxxStatus` | 数据结构 | 纯数据，不加 Spring 注解；需要脱敏的响应字段加 `@Masked` |
| `config` | `XxxConfiguration`、`XxxProperties` | 应用私有装配（按需创建，骨架不提供） | 仅本应用的 `@Configuration` / `@Bean`；框架能力来自自动装配，不在这里声明 |

评审中重点检查的规则：

- **选定一种结构并保持。** 上面的按层划分是默认值。应用功能增多后，按功能划分（`com.hpny.app.order.*`、`com.hpny.app.user.*`，各自包含 web / service / repository）同样合理。不要在同一个应用里混用两种结构。
- **不要重复造轮子。** 先查 `framework-core`：`BigDecimalUtils`、`DateTimeUtils`、`MaskingUtils`、`IdCardUtils`、`HashUtils`、`AesGcmUtils`、`FileUtils`、`CsvUtils`、`ZipUtils`、`BeanMapUtils`、`BeanDiffUtils`、`RequestSignUtils`、`HttpUtils`。
- **错误码。** 框架保留 `1xxxx` 号段（`CommonErrorCode`：`10000`、`10400`、…、`10503`）。业务枚举实现 `ErrorCode` 并使用自有号段，例如订单用 `20001`；在 service 或 repository 层抛出 `BusinessException(errorCode, message)`，由 `GlobalExceptionHandler` 统一转换为 HTTP 状态码与 `ApiResponse`。
- **分页。** 使用 `PageQuery` / `PageResult` / `PageUtils` 并传入排序列白名单；页码从 1 开始，`pageSize` 上限 200。
- **国际化。** 框架**不提供** `MessageSource`，也不做语言协商：框架与 `CommonErrorCode` 的提示语默认是中文。若服务需要多语言，要么让业务 `ErrorCode` 返回稳定的消息 key、在你自己的层翻译，要么自行注册 `MessageSource` 并自定义响应/异常处理 Bean（第 5.3 节）。目前不要假设 `Accept-Language` 会被任何环节识别。

## 4. 配置分层

配置按下列顺序解析，靠后者覆盖靠前者：

| 顺序 | 来源 | 示例 |
| --- | --- | --- |
| 1（最低） | `application.yml` —— 公共默认值 | 端口、应用名、日志级别、功能开关 |
| 2 | `application-{profile}.yml` —— profile 覆盖 | `application-dev.yml`、`application-prod.yml` |
| 3 | 操作系统环境变量 | `SPRING_PROFILES_ACTIVE`、`FRAMEWORK_JWT_SECRET`、`SPRING_DATA_REDIS_HOST` |
| 4（最高） | 命令行与 JVM 系统属性 | `--server.port=8081`、`-Dspring.profiles.active=prod` |

profile 命名约定：

| profile | 用途 | 激活方式 |
| --- | --- | --- |
| `dev` | 本地开发，框架日志较详细 | `SPRING_PROFILES_ACTIVE=dev`、`-Dspring.profiles.active=dev` 或 IDE 运行配置 |
| `local` | 本机私有覆盖，权限与 `dev` 相同 | 同 `dev` |
| `test` | 需要具体配置项的集成测试 | 测试类上加 `@ActiveProfiles("test")` |
| `prod` | 生产 | 部署环境设置 `SPRING_PROFILES_ACTIVE=prod` |

规则：

- `dev` 与 `local` 是 `framework.logging.api.debug-raw-keys` **唯一**生效的 profile（见 `DebugRawKeysPolicy`）。在 `prod`、`test` 或未激活任何 profile 时被忽略，并在启动时打印告警。
- `application.yml` 必须能独立生效：不激活任何 profile 启动也必须可运行。`application` 骨架即按此编写——JWT 关闭、CORS 关闭，并通过 `spring.autoconfigure.exclude` 排除 Redis 自动装配。
  接入真实 Redis 时删除该排除项，并配置 `spring.data.redis.*`（口令等敏感项走环境变量）；随后 `RedisUtils`、`CacheService`、`@RequestLock` 会由自动装配提供。
- `application-prod.yml` 保持精简：日志级别，以及取值来自环境变量的占位符。不提交密码、令牌或与具体环境相关的主机名。
- 密钥与环境相关地址使用不带不安全默认值的占位符，例如 `${FRAMEWORK_JWT_SECRET}` 或 `${REDIS_HOST:localhost}`。占位符默认值只是为了本地方便——绝不用于凭证。

框架配置项（前缀 `framework.*`）：

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `framework.web.cors.enabled` | `false` | 启用时 `allowed-origin-patterns` 必填；`allow-credentials=true` 时含 `*` 的来源模式会被拒绝 |
| `framework.logging.trace-id.enabled` | `true` | `header-name`（`X-Request-Id`）与 `mdc-key`（`traceId`）可配 |
| `framework.logging.api.enabled` | `true` | 访问日志切面；`log-args` / `log-result` 默认 `true` |
| `framework.logging.api.max-payload-length` | `2048` | 更长的参数与返回值会带标记截断 |
| `framework.logging.api.extra-sensitive-keys` | `[]` | 在默认脱敏名单之外追加字段名 |
| `framework.logging.api.debug-raw-keys` | `[]` | 受控明文调试；**仅**在 `dev` / `local` 生效 |
| `framework.jwt.enabled` | `false` | 启用时 `secret` 必填：Base64，解码后至少 32 字节 |
| `framework.jwt.kid` / `previous-keys` | `primary` / `[]` | 密钥轮换；`previous-keys` 仅用于验签 |
| `framework.jwt.issuer` / `audience` / `expiration` / `clock-skew` | `project-framework` / `web` / `12h` / `30s` | `clock-skew` 取值 0-300 秒 |
| `framework.http.connect-timeout` / `follow-redirects` | `3s` / `false` | 仅客户端级配置；单次请求超时与重试次数留在调用点 |
| `framework.http.logging.enabled` | `false` | 出站 HTTP 脱敏日志；`log-headers` 默认 `false`，`max-body-length` 默认 `2048` |

`application` 骨架把三个文件写得简短易读。`application.yml` 只放共享的安全默认值：端口 8080、`spring.application.name=project-application`、开启 TraceId 与 `@ApiLog`、JWT 关闭、CORS 关闭、排除 Redis 自动装配，以及由 Maven 通过 `@project.version@` 注入的 `app.version`。`application-dev.yml` 把 `com.hpny.framework` 与 `com.hpny.app` 提到 DEBUG，并为 `http://localhost:3000`、`http://localhost:5173`、`http://127.0.0.1:5173` 放开 CORS。`application-prod.yml` 把根级别降到 WARN，环境相关信息全部注入。它使用的变量名属于项目约定而非框架契约，可以自由重命名：

| 变量 | 用于 | 含义 |
| --- | --- | --- |
| `JWT_ENABLED` | `dev` / `prod` | 设置 `framework.jwt.enabled`（默认 `false`） |
| `JWT_SECRET` | `dev` / `prod` | Base64 密钥，解码后至少 32 字节 |
| `JWT_ISSUER` / `JWT_AUDIENCE` | `prod` | 覆盖签发者与受众 |
| `CORS_ENABLED` / `CORS_ALLOWED_ORIGINS` / `CORS_ALLOW_CREDENTIALS` | `prod` | 从环境变量控制 CORS |

`application/README.md` 记录了同样的目录结构与完整接口清单。

下面两项看起来像配置，实际是**由 `framework-test` 读取的 JVM 系统属性**，不是 Spring 配置：

- `-Dframework.test.redis.require-docker=true` —— 无 Docker 时让 Redis 测试直接失败（CI 使用）。
- `-Dframework.test.redis.image=redis:7.4-alpine` —— 覆盖 Testcontainers 镜像。

## 5. 业务侧自动装配扩展

### 5.1 框架如何注册 Bean

starter 通过 `framework-spring-boot-starter/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册八个按 classpath 条件生效的自动装配类：`FrameworkAutoConfiguration`、`FrameworkWebAutoConfiguration`、`FrameworkLoggingAutoConfiguration`、`FrameworkHttpLoggingAutoConfiguration`、`FrameworkValidationAutoConfiguration`、`FrameworkValidationWebAutoConfiguration`、`FrameworkRedisAutoConfiguration`、`FrameworkLockAutoConfiguration`。每个 Bean 都带 `@ConditionalOnMissingBean`（`traceIdFilter` 按 Bean **名称**退让），因此业务侧同类 Bean 会获胜。逐项条件见 [ARCHITECTURE.md](ARCHITECTURE.md) 第 3 节。

### 5.2 业务模块注册自己的自动装配

`com.hpny.app` 之外的模块不会被组件扫描，因此必须这样声明 Bean：

```text
modules/order-module/src/main/
├── java/com/hpny/module/order/
│   └── OrderModuleConfiguration.java
└── resources/META-INF/spring/
    └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

`AutoConfiguration.imports` 每行一个全限定类名：

```text
com.hpny.module.order.OrderModuleConfiguration
```

```java
package com.hpny.module.order;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
public class OrderModuleConfiguration {

    @Bean
    @ConditionalOnMissingBean(OrderService.class)
    public OrderService orderService(OrderRepository repository, OrderProperties properties) {
        return new OrderServiceImpl(repository, properties);
    }
}
```

规则：

- 类上用 `@AutoConfiguration`，不要用 `@Configuration`：imports 文件就是自动装配契约，只有 `@AutoConfiguration` 类参与「在用户配置之后执行、可排序」的自动装配阶段。
- 协作者作为方法参数传入。必填参数在协作者缺失时快速失败并给出清晰信息；只有确实可选时才用 `@ConditionalOnBean`（与框架对 Redis 的处理一致）。
- 业务可能需要替换的 Bean 都加 `@ConditionalOnMissingBean`。
- 文件路径必须精确：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，文件名即该注解的全限定名。Spring Boot 3 不再用 `spring.factories` 做自动装配。
- 不要为框架或应用包添加 `@ComponentScan`。跨模块边界扫描来发现业务 Bean，正是重复 Bean 与意外覆盖的来源。

### 5.3 覆盖框架 Bean

替换 Bean 应声明在**用户配置**中——`com.hpny.app` 内的 `@Configuration` 类，或应用显式导入的类。用户配置先于自动装配处理，因此框架的 `@ConditionalOnMissingBean` 能看到它并退让。

| 框架 Bean | 替换方式 |
| --- | --- |
| `GlobalExceptionHandler`、`ValidationExceptionHandler` | 声明同类型 Bean |
| `CorsConfig` | 自行注册 `WebMvcConfigurer`，并设置 `framework.web.cors.enabled=false` |
| `JwtService` | 声明自己的 `JwtService` Bean |
| `CacheService` | 声明自己的实现（本地或二级缓存） |
| `HttpClient` | 声明自己的 Bean；若仍需出站日志，自行用 `SanitizedHttpClient` 包装 |
| `LogSanitizer`、`ApiLogAspect` | 声明同类型 Bean |
| `ValidationUtils`、`JsonUtils`、`RedisUtils`、`RequestLockAspect` | 声明同类型 Bean |
| `traceIdFilter` | 它按 Bean **名称**而非类型退让。再声明一个 `FilterRegistrationBean` 并不会让它消失：需要设置 `framework.logging.trace-id.enabled=false` 并注册自己的过滤器来控制顺序 |

在另一个自动装配类里替换 Bean 虽然可行但很脆弱：两个自动装配之间的顺序只由 `@AutoConfigureBefore` / `@AutoConfigureAfter` 决定，写错就会静默保留框架默认实现。优先使用用户配置。

### 5.4 何时不该用自动装配

应用私有的 Bean——Controller、Service、Repository、`application.yml` 调优——属于 `com.hpny.app` 内的普通 `@Component` / `@Configuration`，由组件扫描发现。只有「需要从一个 jar 中被发现」的能力才需要自动装配。

### 5.5 测试业务侧自动装配

使用 `spring-boot-test` 的 `ApplicationContextRunner` 断言哪些 Bean 出现、哪些不出现：用 `withUserConfiguration(...)` 验证用户 Bean 获胜，用 `FilteredClassLoader` 验证 classpath 条件。现有范例是 `framework-spring-boot-starter/src/test/java/com/hpny/framework/autoconfigure/FrameworkAutoConfigurationTest.java` 与 `NonWebAutoConfigurationTest.java`。

## 6. 依赖与版本管理规范

- **版本号只写在根 POM。** 根 POM 的 `<properties>`（如 `bouncycastle.version`、`jjwt.version`、`mapstruct.version`、`lombok-mapstruct-binding.version`）与 `<dependencyManagement>`（`com.hpny` 框架产物与 MapStruct）是唯一来源。
- **模块 POM 不写版本号。** `application/pom.xml` 依赖 `framework-spring-boot-starter`、`framework-test`、`spring-boot-starter-web`、`mapstruct` 时均不带 `<version>`。
- **新增三方依赖**：在根 POM 增加 `<foo.version>` 属性与 `dependencyManagement` 条目，再在使用它的模块中不写版本地声明。
- **新增内部模块**：在根 POM 增加 `<module>`（第 2.2 节）。随后二选一：增加 `dependencyManagement` 条目 `com.hpny:<artifactId>${project.version}`（根 POM 对 `framework-core`、`framework-spring-boot-starter`、`framework-test`、`project-application` 即如此），使用方不写版本；或者按 `scripts/new-module.ps1` 的假设，在每个使用处写 `<version>${project.version}</version>`。
- **工具链由根 POM 强制**：`maven-enforcer-plugin` 要求 Java `[17,)`、Maven `[3.9,)`；请始终通过 Wrapper 构建（`./mvnw`、`.\mvnw.cmd`），保证本地与 CI 使用同一 Maven 3.9.9。
- **注解处理器集中配置**在根 POM 的 `maven-compiler-plugin` `pluginManagement` 中，顺序为 `lombok` -> `lombok-mapstruct-binding` -> `mapstruct-processor` -> `spring-boot-configuration-processor`（最后一项用于生成 `@ConfigurationProperties` 配置元数据）。顺序不可调换：MapStruct 必须能看到 Lombok 生成的访问器。各模块继承该配置，不要重复声明；若某模块确实需要额外处理器，必须自行声明完整列表——子模块的 `annotationProcessorPaths` 会**替换**父级配置而不是追加，因此更推荐把处理器加到根 POM，让所有模块继承。
- **starter 的可选依赖。** `framework-spring-boot-starter` 把 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis` 标记为 `optional`。使用统一响应、全局异常处理、CORS、TraceId、`@ApiLog`、`@InArray`、`@IdCardValid`、`@RequestLock`、`RedisUtils` 或 `CacheService` 的模块必须显式声明对应 starter——`application/pom.xml` 与 `scripts/templates/pom.xml.tpl` 已给出完整集合。非 Web 模块只需 starter。
- **依赖方向是评审规则**（第 1 节）：`framework-*` 不得依赖 `application`、`modules/*` 或 `examples/demo-app`。
- **发布构建中不出现 SNAPSHOT 与版本范围**；每个依赖都有明确的版本属性。

## 7. 测试、覆盖率门禁与 CI

```powershell
# 全量：编译、测试、打包
./mvnw clean verify

# 单个模块及其依赖模块
./mvnw -pl application -am test

# 单个测试类
./mvnw -pl framework-spring-boot-starter test -Dtest=LogSanitizerTest
```

测试位置与命名：

- 单元测试放在代码旁的 `src/test/java`，命名 `XxxTest`；需要 Spring 或 Testcontainers 的测试命名 `XxxIntegrationTest`（`examples/demo-app` 即遵循此约定）。
- 端点用 `@SpringBootTest` + MockMvc 验证，断言真实状态码与 `ApiResponse` 结构。
- 关注脱敏时，用 Logback 的 `ListAppender` 抓取日志，断言日志中不出现明文密码或令牌（`examples/demo-app` 有此类测试）。
- Redis 测试使用 `framework-test` 的 `@FrameworkRedisTest`（test 作用域）：Testcontainers 启动真实 Redis，并由 `@ServiceConnection` 完成装配。无 Docker 时测试被跳过；传 `-Dframework.test.redis.require-docker=true` 则直接失败。测试中不要硬编码 Redis 地址。
- JWT 测试使用 `JwtTestFactory`，每次调用生成新的 32 字节密钥。

覆盖率：根 POM 已把 JaCoCo 绑定到 `verify` 阶段，因此直接 `./mvnw clean verify` 就会为每个模块写出
`target/site/jacoco/jacoco.csv`；随后由 `scripts/verify-coverage.sh` 执行门禁。

```powershell
./mvnw clean verify
bash scripts/verify-coverage.sh
```

长写法（`org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent verify ...:report`）依然可用，也是 CI 显式调用的形式，但本地无需这样写。

| 门禁 | 行覆盖 | 分支覆盖 |
| --- | --- | --- |
| `framework-core` | 90% | 80% |
| `framework-spring-boot-starter` | 85% | 75% |
| `application` | 85% | 60% |
| `TOTAL`（汇总） | 85% | 75% |

门槛可用 8 个环境变量覆盖：`CORE_LINE_THRESHOLD`、`CORE_BRANCH_THRESHOLD`、`STARTER_LINE_THRESHOLD`、`STARTER_BRANCH_THRESHOLD`、`APP_LINE_THRESHOLD`、`APP_BRANCH_THRESHOLD`、`TOTAL_LINE_THRESHOLD`、`TOTAL_BRANCH_THRESHOLD`。`framework-test` 与 `examples/demo-app` 只汇总到 `TOTAL`，不单独设门槛。报告缺失时脚本直接失败，因此先执行构建。脚本是 bash 脚本：Windows 下请在 Git Bash 或 WSL 中运行。

脚本从**固定模块列表**读取 `target/site/jacoco/jacoco.csv`，并以同一列表汇总 `TOTAL`。该数组当前列出 `framework-core`、`framework-spring-boot-starter`、`framework-test`、`application` 与 `examples/demo-app`，因此 `application` 同时参与逐模块门禁（行 85% / 分支 60%）与 `TOTAL`；新增的 `modules/*` 在加入之前不参与门禁，请与新增模块的改动一并加入。另外根 POM 已把 JaCoCo 绑定到 `verify` 阶段，本地 `clean verify` 就会产出报告，无需额外调用插件。

CI（`.github/workflows/build.yml`）在每次 push、tag 与 pull request 时执行：

1. JDK 17 与 21 矩阵。
2. `docker info` 预检，因为 `@FrameworkRedisTest` 依赖 Testcontainers。
3. `./mvnw -B -ntp clean org.jacoco:jacoco-maven-plugin:0.8.12:prepare-agent verify org.jacoco:jacoco-maven-plugin:0.8.12:report -Dframework.test.redis.require-docker=true`（POM 已把 JaCoCo 绑定到 `verify`，显式目标在当前有冗余，但能让报告生成不依赖未来的 POM 改动）。
4. `bash scripts/verify-coverage.sh`。
5. `new-module.ps1` / `new-project.ps1` 的 `-WhatIf` 冒烟。
6. 上传 surefire / failsafe / JaCoCo 报告为构件。

本地提交前的等价操作是第 3 步（或直接 `./mvnw clean verify`）加第 4 步。

## 8. 构建与发布

### 8.1 本地构建

```powershell
./mvnw clean verify    # 编译、测试、打包、产出 JaCoCo 报告
./mvnw install         # 额外把产物安装到本地 Maven 仓库
```

用 `scripts/new-project.ps1` 生成独立项目之前必须先执行 `install`，否则项目无法解析 `framework-core`、`framework-spring-boot-starter` 与 `framework-test`。在本仓库内构建则不需要：模块之间通过 `relativePath` 互相解析。

各模块把 jar 写入自己的 `target/`。可执行模块由 `spring-boot-maven-plugin` 重新打包，并在可执行 jar 旁保留原产物，例如 `examples/demo-app/target/framework-example-3.0.0.jar` 与 `.jar.original`。

### 8.2 哪些模块可执行

`application` 与 `examples/demo-app` 声明了 `@SpringBootApplication` 类与 `spring-boot-maven-plugin`。库模块（`framework-core`、`framework-spring-boot-starter`、`framework-test`）**不要**声明该插件：没有主类的 jar 重新打包会失败。

```powershell
./mvnw -pl application -am package
java -jar application/target/project-application-<version>.jar
```

版本号来自根 POM 的 `<version>`，所有模块继承；具体文件名可用 `ls application/target` 确认。

### 8.3 运行期 profile 与密钥

```powershell
$env:SPRING_PROFILES_ACTIVE = "prod"
$env:FRAMEWORK_JWT_SECRET = "<Base64 of at least 32 random bytes>"
java -jar application/target/project-application-3.0.0.jar

# JVM 系统属性必须写在 -jar 之前：
java -Dspring.profiles.active=prod -jar application/target/project-application-3.0.0.jar
```

生产环境通过环境变量注入 `SPRING_PROFILES_ACTIVE`、`FRAMEWORK_JWT_SECRET` 以及数据库 / Redis 凭证。`framework.jwt.secret` 解码后不足 32 字节会导致启动失败；框架中不存在任何默认密钥。

上面的变量名沿用 demo-app 的约定（`scripts/new-project.ps1` 以它为模板）；`application` 骨架自身的 profile 读取的是 `JWT_ENABLED` 与 `JWT_SECRET`（第 4 节）。变量名可以随意重命名——只有 `framework.jwt.*` 配置键是契约。

### 8.4 镜像部署注意事项

仓库未附带 Dockerfile，请按可部署模块各自添加。对本框架而言需要注意：

- 基础镜像需带 JDK/JRE 17 运行时，只复制重新打包后的 jar；不要在运行镜像内构建。
- 以非 root 用户运行；各环境保持框架版本一致，差异只体现在 profile 与环境变量。
- 通过环境变量传配置（`SPRING_PROFILES_ACTIVE=prod`、`FRAMEWORK_JWT_SECRET`、`SPRING_DATA_REDIS_HOST` 等），不把环境相关信息烘焙进镜像。
- `logback-spring.xml` 从 `logging.file.path` 读取日志目录（默认 `logs`）。请挂载卷或设置 `logging.file.path=/var/log/app`，否则日志随容器丢失。
- 暴露 `server.port`（默认 8080），健康检查指向 `/actuator/health`（也可用 `/actuator/health/liveness`、`/actuator/health/readiness`）。
- 建议设置 `server.shutdown=graceful`，使滚动更新时存量请求处理完毕。
- 容器必须能访问 Redis、数据库等外部服务；Redis 不可用只影响依赖它的 Bean（`RedisUtils`、`CacheService`、`@RequestLock`），上下文仍可启动。
- **跨越 `v2` 锁 key 格式的滚动发布**：旧实例写 `prefix:Class.method:name=value...`，新实例写 `prefix:v2:Class.method:<sha256>`，重叠期间两者不争用同一个锁 key。把 `@RequestLock(expire=...)` 保持较短（默认 5 秒即可限定窗口），替换实例前先排空在途请求；若该窗口内绝不允许重复提交，宁可在这段时间暂停相关端点，也不要去拉长 TTL——长 TTL 才是节点持锁宕机时真正造成互斥缺口的原因。细节见 [ARCHITECTURE.zh-CN.md](ARCHITECTURE.zh-CN.md) 第 8 节。

### 8.5 发布框架

- **可选，当前不在范围内。** 本仓库按“复制式”使用（第 9 节），框架以源码形式被消费，因此未配置 `distributionManagement`，也没有发布流水线。
- 若后续团队确实需要制品：版本号只有一处（根 POM `<version>`），用 `./mvnw deploy` 发布到内部仓库即可发布 `framework-core`、`framework-spring-boot-starter`、`framework-test`；`application` 通常不发布或仅作模板。对 `new-project.ps1` 而言 `-FrameworkVersion` 就是生成项目里 `framework.version` 的取值，需显式传发布版本；`new-module.ps1` 的父坐标与版本直接取自根 POM，其 `-FrameworkVersion` 仅为提示值，不一致只告警。

## 9. 把本仓库复制为项目基座

本仓库是长期维护的**基座**，不是业务项目。推荐“复制式”工作流：为每个新项目复制整个仓库，在副本里开发；基座继续演进，但不吸收业务代码。

### 9.1 副本应保留的内容

| 路径 | 是否保留 | 原因 |
| --- | --- | --- |
| `pom.xml`、`.mvn/`、`mvnw*` | 保留 | Maven Wrapper 与集中构建规范是基座的约定 |
| `framework-core`、`framework-spring-boot-starter`、`framework-test` | 保留 | 框架本体；升级在此进行，不要改到 `application` 里 |
| `application` | 保留（改名） | 应用入口与分层骨架；替换 artifactId、包名、应用名与端口 |
| `scripts/` | 保留 | `new-module.ps1`、`new-project.ps1`、`verify-coverage.sh` 在副本中继续可用 |
| `.github/workflows/build.yml` | 保留 | 副本继承同一套验证流水线 |
| `docs/` | 保留（可裁剪） | 保留 `DEVELOPMENT`/`SECURITY`/`ARCHITECTURE` 作为约定；分叉后 `ROADMAP` 意义不大 |

### 9.2 副本应删除的内容

- `examples/demo-app` —— 框架能力示例；只有还需要参考时才保留。
- `logs/`、`target/`、`**/target/` —— 构建与运行产物（已被 git 忽略，手工复制时删除）。
- `.git` —— 副本应成为独立仓库；除非要跟踪基座更新，否则不要共享历史。
- `application` 中的示例接口与测试（有第一个业务功能后可删除 `Example*`；`ActuatorEndpointTest` 可作为模板保留）。
- 不要删除 `framework-spring-boot-starter/src/main/resources/...` —— 那是框架对外能力，不是示例代码。

### 9.3 副本的改名清单

1. 根 POM 的 `artifactId` / `name` / `description`（当前为 `project-framework`）。
2. `application` 的 artifactId（`project-application`）、`spring.application.name`、`Application` 所在包（`com.hpny.app`）、`server.port`。
3. `framework.jwt.issuer` / `audience` 默认值，以及网关约定的 `X-Request-Id` 等。
4. 若希望新模块使用自有 groupId，调整 `scripts/new-module.ps1` 的调用参数；父坐标与版本直接取自根 POM，`-HostPackage` 只影响生成 README 中的扫描提示。
5. CI 工作流名称与上传制品名。

### 9.4 基座与副本的维护边界

- 基座不接受业务代码。只对某个项目有意义的改动，放到副本里。
- 修复框架或工程规范的改动放基座，再按需回移到副本（cherry-pick 或手工移植）。不要把基座整体合并进副本——删除的示例模块、改过的 artifactId 会让冲突噪声很大。
- 需要跟踪基座更新时，在副本里添加远端（`git remote add base <url>`），只 cherry-pick 需要的框架提交；把副本自身的改名放在单独的小提交里，避免与基座改动冲突。
- 副本的版本号可以与基座不同。这没问题：副本是应用，基座是基础设施。

## 10. 扩展检查清单

提交 pull request 前逐项确认：

| 方面 | 检查项 |
| --- | --- |
| 依赖 | 新依赖在根 POM 有版本属性与 `dependencyManagement` 条目；模块 POM 不写版本号 |
| 依赖 | 新模块出现在根 POM `<modules>`、`dependencyManagement` 中；需要门禁时同时加入 `scripts/verify-coverage.sh` |
| 依赖 | 没有 `framework-*` 模块依赖 `application`、`modules/*` 或 `examples/demo-app` |
| 依赖 | 注解处理器在根 POM `pluginManagement` 中按正确顺序配置；模块若重复声明会替换父级列表，因此优先加到根 POM |
| 分层 | 代码位于 `web` / `service` / `repository` / `model` / `mapper`（仅应用私有装配才加 `config`），且同一应用只用一种结构 |
| 分层 | Controller 返回 `ApiResponse<T>`，不含业务逻辑与事务 |
| 分层 | 没有重复实现框架已有工具 |
| 错误码 | 新业务错误码使用自有 `ErrorCode` 枚举（`2xxxx` 号段），以 `BusinessException` 抛出 |
| 配置 | 不提交密钥与环境相关信息；生产环境读取环境变量 |
| 配置 | `application.yml` 在无 profile 时可启动；`application-prod.yml` 保持精简 |
| 配置 | `framework.logging.api.debug-raw-keys` 只在 `dev` / `local` 使用 |
| 安全 | CORS 保持关闭，或启用时使用明确的来源模式；有凭证时不用通配符 |
| 安全 | JWT 保持关闭，除非提供了解码后至少 32 字节的 Base64 密钥 |
| 日志 | 新增敏感字段名加入 `framework.logging.api.extra-sensitive-keys`；凭证对象绝不 `toString()` 进日志 |
| 日志 | `@ApiLog` 是刻意为之；超长或敏感端点关闭 `args` / `result` |
| 自动装配 | 模块中的业务 Bean 通过 `META-INF/spring/...AutoConfiguration.imports` 注册，类上用 `@AutoConfiguration` 与 `@ConditionalOnMissingBean` |
| 自动装配 | 被替换的框架 Bean 声明在用户配置中，而非另一个自动装配类中 |
| 国际化 | 需要多语言时，消息 key 由业务 `ErrorCode` 提供并在自己的层翻译；框架不提供 `MessageSource` |
| 测试 | 新行为有测试；Redis 测试使用 `@FrameworkRedisTest`；除非 `require-docker=true`，否则不依赖 Docker |
| 测试 | 带 JaCoCo 的构建下 `bash scripts/verify-coverage.sh` 通过 |
| 文档 | 变更涉及 README / ARCHITECTURE / SECURITY / ROADMAP 时，中英文同步更新 |

## 11. 延伸阅读

| 文档 | 用于了解 |
| --- | --- |
| [README.zh-CN.md](../README.zh-CN.md)（[English](../README.md)） | 目录结构、快速开始、能力与配置参考 |
| [ARCHITECTURE.zh-CN.md](ARCHITECTURE.zh-CN.md)（[English](ARCHITECTURE.md)） | 请求链路、自动装配条件、日志与 JWT 设计、已知边界 |
| [SECURITY.zh-CN.md](SECURITY.zh-CN.md)（[English](SECURITY.md)） | 内置安全措施，以及上线前使用方必须自行处理的事项 |
| [ROADMAP.zh-CN.md](ROADMAP.zh-CN.md)（[English](ROADMAP.md)） | 剩余改进、优先级与已否决的方案 |
