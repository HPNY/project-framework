# project-application

生产形态的业务应用骨架：在 `framework-spring-boot-starter` 之上给出一套可直接运行、可直接替换的分层示例业务、
统一响应与异常处理、脱敏访问日志、TraceId、分环境配置与 `logback-spring.xml` 模板。

> 示例业务（`Example`）使用**内存仓储**，不依赖 Redis、数据库或 Docker；应用重启后数据清空。

## 1. 目录结构

```text
application/
├── pom.xml                                         # parent=com.hpny:project-framework，可执行 jar
├── README.md
└── src/
    ├── main/java/com/hpny/app/
    │   ├── Application.java                        # 主类（只扫描 com.hpny.app）
    │   ├── model/Example.java                      # 领域模型
    │   ├── mapper/ExampleMapper.java               # MapStruct：DTO <-> 模型
    │   ├── repository/ExampleRepository.java       # 仓储接口
    │   ├── repository/impl/InMemoryExampleRepository.java  # 内存实现（示例，可替换）
    │   ├── service/ExampleService.java             # 业务接口
    │   ├── service/impl/ExampleServiceImpl.java    # 业务实现：校验、排序分页、时间戳
    │   └── web/
    │       ├── ExampleController.java              # 示例 CRUD（ApiResponse + @Valid + @ApiLog）
    │       ├── ExampleRequest.java                 # 入参 DTO（Jakarta Validation）
    │       ├── ExampleView.java                    # 响应 DTO
    │       └── SystemController.java               # GET /api/v1/system/info
    ├── main/resources/
    │   ├── application.yml                         # 公共安全默认值（8080、JWT 关闭、Redis 不启用）
    │   ├── application-dev.yml                     # 本地：框架 DEBUG、本地 CORS、JWT 由环境变量控制
    │   ├── application-prod.yml                    # 生产：WARN、CORS/JWT 全部环境变量注入
    │   └── logback-spring.xml                      # 控制台 + info/error 滚动文件（带 traceId）
    └── test/
        ├── java/com/hpny/app/ApplicationTests.java
        ├── java/com/hpny/app/web/ActuatorEndpointTest.java
        ├── java/com/hpny/app/web/ExampleEndpointTest.java
        ├── java/com/hpny/app/web/SystemEndpointTest.java
        └── resources/logback-test.xml              # 测试只输出控制台，不写日志文件
```

## 2. 快速开始

```bash
# 首次执行一次：把框架模块发布到本地仓库（干净克隆必需）
./mvnw install -DskipTests

# 本地开发（激活 dev profile，默认端口 8080）
SPRING_PROFILES_ACTIVE=dev ./mvnw -pl application spring-boot:run

# 或打包后运行（Windows 用 mvnw.cmd）
./mvnw -pl application -am clean package -DskipTests
java -jar application/target/project-application-3.0.0.jar --spring.profiles.active=dev
```

> **不要给 `spring-boot:run` 加 `-am`**：它是直接目标调用，会在 reactor 的每个项目上执行，而 `framework-core`/`framework-spring-boot-starter` 没有启动类，会直接报 `Unable to find a suitable main class`。`-am` 只能用于生命周期阶段（如 `clean package`、`test`）。

PowerShell 设置环境变量：`$env:SPRING_PROFILES_ACTIVE = "dev"`。

说明：`application.yml` **不预设**激活 profile，未指定时使用 Spring 的 `default` profile（JWT 关闭、CORS 关闭、INFO 日志），
避免生产环境忘记切换 profile 时意外套用 dev 的 DEBUG 与本地 CORS；本地开发请显式使用 `dev`。

## 3. 接口清单

所有接口返回框架统一响应 `ApiResponse`：`{ "code": "10000", "message": "操作成功", "result": ... }`。

| 方法 | 路径 | 说明 | 成功 `result` |
| --- | --- | --- | --- |
| GET | `/api/v1/examples` | 分页查询；参数 `pageNumber`（从 1 开始）、`pageSize`（1–200）、`sortColumn`（白名单：`id`/`name`/`createdAt`）、`sortOrder`（`asc`/`desc`） | `PageResult<ExampleView>`：`list`、`pageNumber`、`pageSize`、`totalNum`、`totalPage`、`hasPrevious`、`hasNext` |
| GET | `/api/v1/examples/{id}` | 按主键查询 | `ExampleView` |
| POST | `/api/v1/examples` | 创建；`@Valid` 校验名称非空且 ≤64 字符、描述 ≤200 字符 | `ExampleView`（`enabled` 未传默认 `true`） |
| PUT | `/api/v1/examples/{id}` | 全量更新；`name` 必填，`description` 传 `null`/省略即清空，`enabled` 省略保持原值 | `ExampleView` |
| DELETE | `/api/v1/examples/{id}` | 删除 | `null` |
| GET | `/api/v1/system/info` | 系统信息 | `{ "name": "project-application", "version": "3.0.0", "profile": "default" }` |
| GET | `/actuator/health` | 健康检查（含 `liveness` / `readiness` 探针分组） | Actuator 原生响应：`{ "status": "UP", "groups": [...] }` |
| GET | `/actuator/info` | 应用元数据：`app`、`build`、`java` | Actuator 原生响应 |

`env` / `beans` / `configprops` / `mappings` 等端点**未暴露**（返回 404），避免泄漏环境变量与 Bean 定义。

约定：

- 创建接口返回 HTTP 200（而非 201），与框架统一响应保持一致；分页接口由 `PageUtils.toPageable` 校验/解析、`PageUtils.of` 生成元数据。
- 写操作（POST/PUT/DELETE）标注 `@ApiLog`，日志经 `LogSanitizer` 脱敏；GET 接口不记录参数与返回值，避免日志膨胀。
- 错误响应：参数/校验失败 HTTP 400 + `code=10400`；资源不存在 HTTP 404 + `code=10404`；名称重复 HTTP 409 + `code=10409`；未知异常 HTTP 500 + `code=10500`（细节只写服务端日志，不回显堆栈）。

### curl 示例

```bash
curl -s http://localhost:8080/api/v1/system/info

curl -s -X POST http://localhost:8080/api/v1/examples \
  -H "Content-Type: application/json" \
  -H "X-Request-Id: demo-trace-0001" \
  -d '{"name":"alpha","description":"第一个示例"}'

curl -s "http://localhost:8080/api/v1/examples?pageNumber=1&pageSize=2&sortColumn=name&sortOrder=desc"

curl -s -X PUT http://localhost:8080/api/v1/examples/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"alpha-2","description":"更新后的描述","enabled":false}'

curl -s -X DELETE http://localhost:8080/api/v1/examples/1
```

## 4. 配置说明

| 配置项 | 位置 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `server.port` | `application.yml` | `8080` | 服务端口，可用 `SERVER_PORT` 覆盖 |
| `spring.application.name` | `application.yml` | `project-application` | 应用名，也被 logback 用作日志文件名前缀 |
| `spring.autoconfigure.exclude` | `application.yml` | 排除 `RedisAutoConfiguration` | 示例明确不启用 Redis；`RedisUtils`/`CacheService`/`RequestLockAspect` 随之不注册 |
| `framework.logging.trace-id.*` | `application.yml` | 开启，请求头 `X-Request-Id`，MDC key `traceId` | 响应头回显 traceId，日志格式携带 `[traceId=...]` |
| `framework.logging.api.*` | `application.yml` | 开启，参数/返回值脱敏，单条截断 2048 | 仅对 `@ApiLog` 生效 |
| `framework.jwt.enabled` | `application.yml` | `false` | 公共默认关闭；dev/prod 仅由环境变量占位 |
| `framework.web.cors.enabled` | `application.yml` | `false` | 公共默认关闭 |
| `logging.level.*` | base/dev/prod | base `info`；dev `debug`；prod `warn` | dev 下 `com.hpny.framework`、`com.hpny.app` 为 DEBUG |
| `app.version` | `application.yml` | `@project.version@`（Maven 过滤为 `3.0.0`） | 由 `spring-boot-starter-parent` 的资源过滤替换，供 `/api/v1/system/info` 返回 |

### 4.1 dev profile（本地）

- 日志：`root=info`、`com.hpny.framework=debug`、`com.hpny.app=debug`。
- CORS：开启，允许 `http://localhost:3000`、`http://localhost:5173`、`http://127.0.0.1:5173`，`allow-credentials=true`（均为明确来源，无通配符）。
- JWT：默认关闭，仅占位 `enabled: ${JWT_ENABLED:false}`、`secret: "${JWT_SECRET:}"`；需要本地联调时设置 `JWT_ENABLED=true` 与 `JWT_SECRET`。

### 4.2 prod profile（生产）

- 日志：`root`、`com.hpny.framework`、`com.hpny.app` 均为 `warn`；`framework.logging.api.debug-raw-keys` 强制为空。
- CORS：`enabled: ${CORS_ENABLED:false}`、`allowed-origin-patterns: "${CORS_ALLOWED_ORIGINS:}"`（逗号分隔）、`allow-credentials: ${CORS_ALLOW_CREDENTIALS:false}`。开启但未配置来源时 `CorsConfig` 会启动失败（快速暴露配置错误）。
- JWT：`enabled: ${JWT_ENABLED:false}`、`secret: "${JWT_SECRET:}"`、`issuer: ${JWT_ISSUER:project-framework}`、`audience: ${JWT_AUDIENCE:web}`。**文件中没有任何明文密钥**；启用时必须由环境变量或密钥管理系统注入 Base64 编码的至少 32 字节随机密钥。

```bash
# 生产启用 JWT 示例（密钥在部署环境中生成/注入，不写入仓库）
export JWT_ENABLED=true
export JWT_SECRET="$(openssl rand -base64 48)"
export SPRING_PROFILES_ACTIVE=prod
```

### 4.3 启用 Redis（接入真实项目时）

1. 删除 `application.yml` 中 `spring.autoconfigure.exclude` 下的 `RedisAutoConfiguration`（以及 `spring.data.redis.repositories.enabled: false`，如需要 Redis Repository）。
2. 通过环境变量注入连接信息，例如 `SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT`、`SPRING_DATA_REDIS_PASSWORD`（不要把口令写进配置文件）。
3. 引入后可注入 `RedisUtils` / `CacheService`，并可使用 `@RequestLock`；不要用 Redis 承担示例业务的存储后再保留内存仓储。

### 4.4 运行时基础设施：Actuator 与可选接口文档

`application.yml` 默认只暴露 `health` 与 `info`：

- `GET /actuator/health`：健康状态；`management.endpoint.health.probes.enabled=true` 时同时提供 `/actuator/health/liveness` 与 `/actuator/health/readiness`，供容器编排平台使用。
- `GET /actuator/info`：合并 `app.*`（来自 `info.*` 配置）、`build`（`spring-boot-maven-plugin:build-info` 生成）、`java`（JVM 版本）三段信息，便于排障时确认部署版本与 JDK。
- `management.endpoint.health.show-details=never` 且未暴露 `env`/`beans`/`configprops`/`mappings`，避免泄漏环境变量、连接串与 Bean 定义。

可选接口文档由 Maven profile 控制，默认不引入依赖：

```bash
./mvnw install -DskipTests   # 首次一次：发布框架模块到本地仓库
./mvnw -pl application -Popenapi spring-boot:run   # Windows: .\mvnw.cmd -pl application -Popenapi spring-boot:run
```

启用后访问 `/v3/api-docs`（OpenAPI JSON）与 `/swagger-ui/index.html`。不需要时在复制出的项目里直接删除该 profile 即可；首次启用需要联网下载 `springdoc` 相关依赖。

## 5. 如何替换为真实业务代码

1. **模型**：把 `model/Example` 替换为真实领域模型。使用 JPA/MyBatis 时改为对应实体并保留时间字段由 Service 统一赋值。
2. **仓储**：保留 `repository/ExampleRepository` 的接口语义（或直接改用 Spring Data Repository）；把 `InMemoryExampleRepository` 替换为数据库实现，并在数据库上建立 `name` 唯一索引。完成后可删除内存实现及其 `synchronized` 约束。
3. **映射**：在 `mapper/ExampleMapper` 中补充真实字段映射；`componentModel = "spring"` 的 MapStruct 实现类由注解处理器生成，Lombok + MapStruct 的注解处理器顺序统一由根 POM `pluginManagement` 管理，本模块不重复声明。
4. **业务**：在 `service/ExampleService`/`ExampleServiceImpl` 中实现校验、事务（加 `@Transactional`）、业务异常（`BusinessException` + `ErrorCode`）；控制器不做业务判断。
5. **接口**：在 `web/` 下按资源新增 Controller，统一返回 `ApiResponse`，入参用 `@Valid` + Jakarta Validation，写操作加 `@ApiLog`，分页用 `PageQuery` + `PageUtils`（排序字段必须显式白名单）。
6. **配置**：真实业务配置放 `application.yml`，环境差异放 `application-{profile}.yml`；密钥、口令、允许来源一律用 `${ENV_VAR:default}` 占位，不要写进配置文件。
7. **测试**：沿用 `@SpringBootTest` + `@AutoConfigureMockMvc`（默认 MOCK 环境，不起端口、不依赖 Redis）；内存仓储用 `@BeforeEach` 清理，数据库实现用 Testcontainers（可参考 `framework-test`）。
8. **新业务模块**：需要独立 Maven 模块时使用根目录 `scripts/new-module.ps1` 生成，再在 `application/pom.xml` 中添加依赖。

## 6. 测试

```bash
./mvnw -pl application -am test
```

| 测试类 | 覆盖点 |
| --- | --- |
| `ApplicationTests` | `@SpringBootTest` 上下文加载；`ExampleService`/Controller Bean 存在；默认不注册 `RedisUtils` 与 `JwtService` |
| `ExampleEndpointTest` | MockMvc 覆盖 CRUD、分页元数据与白名单排序、`@Valid` 400、重名 409、不存在 404、`@ApiLog` 成功日志与 traceId 透传；`@BeforeEach` 清空内存仓储 |
| `SystemEndpointTest` | `GET /api/v1/system/info` 返回应用名、Maven 过滤后的版本与 profile |
| `ActuatorEndpointTest` | `/actuator/health` 与 liveness/readiness 探针为 UP；`/actuator/info` 含 `app`/`build`；`env`/`beans`/`configprops`/`mappings` 保持 404 |

## 7. 安全默认值与残余风险

- 公共配置默认关闭 JWT 与 CORS；dev 的 CORS 来源为明确本地地址，prod 的来源/凭证/开关均由环境变量注入，`application-prod.yml` 不含明文密钥。
- **接口默认没有认证鉴权**：框架只提供 `JwtService` 能力，本模块未实现登录、签发、鉴权过滤器或拦截器；对外暴露前必须由业务接入认证与权限控制。
- 内存仓储数据在重启后丢失，且名称唯一性仅靠单实例 `synchronized` 保证；多实例部署需改用数据库唯一约束与事务。
- `spring-boot-starter-data-redis` 仍在依赖中（便于按需启用），只是运行时排除了 Redis 自动装配；如需最小化依赖可删除该依赖及 `application.yml` 中的排除项。
- Actuator 仅暴露 `health`/`info` 且健康详情不展示组件；若后续接入数据库/Redis，`health` 只会反映可用性状态，不会暴露连接信息。
- OpenAPI 依赖默认不引入（profile 控制），启用时需保证可访问 Maven 中央仓库。
- 已引入 Actuator 并只暴露 `health`/`info`（见 §4.4）；未引入限流与优雅停机（`server.shutdown=graceful` 需自行配置），生产需按部署规范补充镜像/探针与限流策略。
- `@ApiLog` 仅覆盖写操作，GET 接口不记录访问明细；如需审计查询行为请按接口单独标注，并确认日志脱敏字段列表。
- 日志写入 `logging.file.path`（默认 `logs/`），容器部署时应挂载到持久卷或明确接受日志随容器销毁。
- 版本号通过 Maven 资源过滤 `@project.version@` 注入 `application.yml`；若在 IDE 中绕过 Maven 直接运行原始资源，`/api/v1/system/info` 可能返回未替换的占位符，请以 Maven 构建产物为准。
