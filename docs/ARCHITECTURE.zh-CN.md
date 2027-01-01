# 架构与扩展说明

[English](ARCHITECTURE.md) | [简体中文](ARCHITECTURE.zh-CN.md)

## 1. 设计目标

本框架面向 Java 17 / Spring Boot 3 的单体业务服务，目标是：

1. 把数值、日期、证件、摘要、加密、日志、异常、分页、Redis、防重提交等通用能力收敛为可版本化依赖，避免在多个项目之间复制。
2. 基础依赖面尽量小：`framework-core` 完全无 Spring 依赖，可单独用于定时任务、批处理等非 Web 场景。
3. 默认安全：无硬编码密钥、默认不开启 CORS、日志默认脱敏、异常不泄漏堆栈。
4. 显式接入：访问日志通过 `@ApiLog` 标记；JWT 默认关闭；Redis 能力仅在需要时调用。

## 2. 模块与依赖

```text
framework-core
   ▲
   │（工具类）
framework-spring-boot-starter
   ▲
   │（依赖 + 自动装配）
examples/demo-app（或脚本生成的新业务服务）
```

- `framework-core` 没有 Spring 依赖，可单独作为工具库用于定时任务、批处理或其他非 Web 服务。仅 BouncyCastle（`bcprov-jdk18on`）用于 SM3，且标记为 `optional`，不会强制传递给下游。
- `framework-spring-boot-starter` 以 `optional` 方式声明 Web、Validation、AOP、Redis，并始终引入 JJWT；通用组件按 classpath 条件注册为 Bean（见第 12 节依赖治理）。
- `framework-test` 是独立的测试支持模块，使用方以 `test` scope 引入；提供 `@FrameworkRedisTest`（基于 Testcontainers 的真实 Redis，经 `@ServiceConnection` 自动连接）与 `JwtTestFactory`。Testcontainers 是普通依赖，只进入测试类路径；检测不到 Docker 时 `@FrameworkRedisTest` 自动跳过。
- `examples/demo-app` 不扫描框架包；它同时是新项目模板，并显式声明 `spring-boot-starter-web` / `-validation` / `-aop` / `-data-redis` 四个原本由 Starter 传递的依赖。
- 根 POM 统一管理版本；第三方版本：Spring Boot 3.5.16、JJWT 0.12.5、BouncyCastle 1.78.1。

## 3. 自动装配

入口为 `FrameworkAutoConfiguration`，用 `@AutoConfiguration` 标注，通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册；Bean 方法通过条件注解决定是否装配：

| Bean | 条件 |
| --- | --- |
| `GlobalExceptionHandler` | Servlet Web 应用；不存在同类型 Bean |
| `CorsConfig` | `framework.web.cors.enabled=true`；不存在同类型 Bean |
| `FilterRegistrationBean<TraceIdFilter>` | Servlet Web 应用；`framework.logging.trace-id.enabled` 默认 true |
| `LogSanitizer` | 存在 `ObjectMapper`——**必需依赖**，缺失时快速失败 |
| `ApiLogAspect` | `LogSanitizer` 为**必需**（缺失时快速失败）；AspectJ 可用；`framework.logging.api.enabled` 默认 true |
| `JwtService` | `framework.jwt.enabled=true`；不存在同类型 Bean |
| `RedisUtils` | 存在 `StringRedisTemplate`、`ObjectMapper`——Redis 是**可选**的，因此此处安静降级 |
| `CacheService`（`RedisCacheService`） | 存在 `StringRedisTemplate`、`ObjectMapper`——同上属可选装配；不存在同类型 Bean 时创建，业务可自定义实现覆盖 |
| `RequestLockAspect` | 存在 `StringRedisTemplate`——同上，属可选装配；AspectJ 可用 |
| `JsonUtils` | 存在 `ObjectMapper`——**必需依赖**，缺失时快速失败 |
| `ValidationUtils` | 存在 `Validator`——**必需依赖**，缺失时快速失败 |
| `HttpClient` | 不存在用户自定义的 `HttpClient` Bean 时创建；由 `framework.http.*` 配置，并作为单例共享（它持有连接池与选择器线程）。`framework.http.logging.enabled=true` 时返回包装后的 `SanitizedHttpClient` |

自动装配排在 `RedisAutoConfiguration` 和 `JacksonAutoConfiguration` 之后，确保可以复用 Boot 创建的 `StringRedisTemplate` 与 `ObjectMapper`。业务项目可以声明同类型 Bean 覆盖默认实现。

> 为什么两种写法并存：`@ConditionalOnBean` **只**用于协作者确实可选的场景（Redis）。协作者必需时（日志脱敏器需要 `ObjectMapper`、校验需要 `Validator`、切面需要 `LogSanitizer`），Bean 方法把协作者作为必需参数，缺失时带清晰原因让上下文启动失败，而不是静默关闭某项能力。判断标准只有一条：*没有它框架还能正常工作吗？*

**自动装配已拆分为 8 个按 classpath 条件加载的配置类**（全部登记在 `AutoConfiguration.imports`）：
`FrameworkAutoConfiguration`（核心：`HttpClient` 默认实现、`MdcTaskDecorator`、`JsonUtils`、`JwtService`）、
`FrameworkWebAutoConfiguration`（全局异常、CORS、TraceId 过滤器，仅 Servlet Web）、
`FrameworkLoggingAutoConfiguration`（`LogSanitizer` 与 `ApiLogAspect`，需 Jackson + spring-web + Servlet API）、
`FrameworkHttpLoggingAutoConfiguration`（开启 `framework.http.logging.enabled` 时的 `SanitizedHttpClient`）、
`FrameworkValidationAutoConfiguration`（`ValidationUtils`）、`FrameworkValidationWebAutoConfiguration`（`ConstraintViolationException` 处理）、
`FrameworkRedisAutoConfiguration`（`RedisUtils` / `CacheService`）、`FrameworkLockAutoConfiguration`（`RequestLockAspect`）。
因此缺少 Web / Validation / AOP / Redis 依赖的非 Web 应用可以只引入 Starter 正常启动，不加载对应能力的 Bean。

## 4. 请求处理链路

```text
HTTP 请求
  │
  ▼
TraceIdFilter ─── 校验/生成 X-Request-Id，写入 MDC.traceId 与响应头
  │
  ▼
Spring MVC ───── 路由、参数绑定与 Bean Validation
  │
  ▼
@RequestLock（如存在） ── Redis SET NX 获取锁，失败返回 429
  │
  ▼
@ApiLog（如存在） ────── 环绕 Controller，记录脱敏参数/结果/耗时/异常
  │
  ▼
Controller → Service → Repository
  │
  ├─ 正常：ApiResponse<T>（code=10000, message, result）
  └─ 异常：GlobalExceptionHandler → 对应 HTTP 状态 + ApiResponse
  │
  ▼
TraceIdFilter finally ── 恢复 MDC 原值，避免线程复用串号
```

切面顺序：`RequestLockAspect` 为 `Ordered.HIGHEST_PRECEDENCE + 10`，包在业务事务外层（若业务添加 `@Transactional`），因此方法返回或抛出后先生成事务结果，再释放锁；锁释放使用 Lua 比较锁值，不会误删已过期的他人锁。

## 5. 日志设计

### 5.1 访问日志

- 切点仅匹配 `@ApiLog` 或标注该注解的类，不再硬编码业务包，也不会自动拦截所有接口。
- 记录字段：`outcome`（success/failure/error）、`target`、`httpMethod`、`uri`、`elapsedMs`、`args`、`result` 或 `error`。
- 不记录请求头、Authorization、查询字符串、文件内容或流内容。
- 业务异常（`BusinessException` 且 HTTP 状态 < 500）记 WARN，不打印堆栈；其他异常记 ERROR 并带堆栈后原样抛出。
- `ApiLogAspect` 将方法形参名（可用时）传给 `LogSanitizer.sanitizeArguments`，参数以命名对象记录，使 `token`/`password` 即使值看起来普通也按名脱敏。`LogSanitizer` 先复制调用方的 `ObjectMapper` 并注册日志专用序列化器（嵌套 `byte[]`、`MultipartFile`、Servlet 对象与流只输出摘要），再把敏感字段整值替换为 `"***"`；所有字符串叶子、表单/query 值、JSON 文本节点与错误摘要还会经过 `sanitizeText`，掩盖紧凑 JWT、Bearer 令牌、PEM 私钥与敏感 `key=value` 片段，最后按 `max-payload-length` 截断。每个请求单独处理，不共享可变序列化状态。
- 受控本地排障：`framework.logging.api.debug-raw-keys`（默认空）由 `DebugRawKeysPolicy` 仅在 active/default profiles 含 `dev` 或 `local` 时解析；其它 profile 下一律忽略并在启动时告警。生效时同样打印启动告警，且只对名称精确匹配、值为 `String`/`CharSequence`/`Character` 的参数/结果字段输出明文——容器、数组、`byte[]`、`MultipartFile`、Servlet 对象与安全摘要仍脱敏，明文值不再经过 `sanitizeText` 内容脱敏。自动装配的 `ApiLogAspect` 注入该集合；保留的两参构造器始终使用空集合，因此业务自行注册的切面不会继承白名单。
- 失败诊断：`errorSummary` 仅追加直接 cause 的**简单类名**（如 `(cause=SignatureException)`），不输出 cause message，因此 JWT 失败可定位而不会泄漏其文本。

### 5.2 MDC 与日志模板

`TraceIdFilter` 校验传入的请求 ID 必须为 8–64 位 `[A-Za-z0-9._-]`，否则重新生成 32 位十六进制 ID，防止日志注入。`logback-spring.xml` 通过 `%X{traceId:-}` 输出到控制台与文件。

推荐模板位于 `examples/demo-app/src/main/resources/logback-spring.xml`：

- 控制台带颜色；
- INFO 滚动文件，`SizeAndTimeBasedRollingPolicy`，默认 100MB/文件、保留 30 天、总量上限 10GB；
- ERROR 单独滚动文件，保留 60 天、总量上限 5GB；
- 文件扩展名为 `.log.gz`，压缩历史文件；
- 日志路径取 `logging.file.path`（默认 `logs`），文件名前缀取 `spring.application.name`。

当前使用同步 Appender；访问量大的服务可在外层包 `AsyncAppender`，并确保优雅停机时刷盘。

## 6. JWT 设计

- 仅实现 HS256，`JwtService` 构造时解析 Base64 密钥并要求至少 32 字节；解析器显式限定算法、签发者和受众。
- 签发时强制生成/覆盖 `iss/sub/aud/iat/nbf/exp/jti`，并过滤调用方自定义声明中的保留字段。
- 解析失败统一抛 `JwtTokenException`（HTTP 401）；过期与非法在消息上区分，但对外错误码一致。
- `clock-skew` 默认 30 秒、最大 300 秒，缓解多节点时钟偏差。
- 密钥轮换：签发头携带当前 `kid`（`framework.jwt.kid`，默认 `primary`）；`framework.jwt.previous-keys` 中的旧密钥只参与验签、不再签发。轮换时把旧密钥连同其 `kid` 加入 `previous-keys`、替换当前 `secret`/`kid`，旧令牌在过期前仍可用；超过令牌有效期后移除旧密钥即可。带 `kid` 的令牌严格使用对应密钥验签（未知 kid 直接判无效）；升级前不带 `kid` 的历史令牌会依次尝试当前密钥与 `previous-keys`。配置重复 kid、空 kid、非法/过短旧密钥会在启动时快速失败。
- 不依赖 token 的排障：为 `com.hpny.framework.security.JwtService` 打开 DEBUG 后，每次校验失败输出一行 `jwt_validation_failed reason=<expired|malformed|bad-signature|unsupported|missing-claim|invalid|missing-token> kid=<清洗后 kid 或 -> fingerprint=<12 位十六进制>`。`fingerprint` 为 `SHA-256(token)` 前 12 位小写十六进制，`kid` 取自令牌头并清洗为 `[A-Za-z0-9._:-]`、截断到 64 字符。日志不包含 token、其声明与异常 message；DEBUG 关闭时不计算指纹、不解析令牌头。这正是默认脱敏仍可排障的原因：用指纹关联，需要解析原文时只在 `dev`/`local` 配合 `debug-raw-keys` 在本机进行。
- **不包含**：用户登录、密码校验、角色权限、刷新令牌、吊销列表。这些需结合 Spring Security、Redis 与会话策略实现；在需要退出即失效的场景，不能只依赖无状态 JWT。

## 7. 扩展方式

| 需求 | 扩展点 |
| --- | --- |
| 自定义错误码 | 业务枚举实现 `ErrorCode`，抛 `BusinessException(errorCode, message)` |
| 替换统一响应或异常处理器 | 定义自己的 Bean，框架 Bean 使用 `@ConditionalOnMissingBean` 让位 |
| 自定义 JWT 声明 | `createToken(subject, claims)`；保留字段不可覆盖 |
| 跳过某个接口日志 | 不标 `@ApiLog`，或 `@ApiLog(args=false, result=false)` |
| 追加脱敏字段 | `framework.logging.api.extra-sensitive-keys` |
| 本地明文排障 | `dev`/`local` profile 下的 `framework.logging.api.debug-raw-keys`；其它环境忽略并告警 |
| 自定义脱敏规则 | 提供自己的 `LogSanitizer` Bean，或替换 `ApiLogAspect` |
| 自定义缓存实现 | 定义自己的 `CacheService` Bean（如本地 / 两级缓存），框架的 `RedisCacheService` 用 `@ConditionalOnMissingBean` 让位 |
| 自定义 CORS | 开启属性配置，或自行注册 `WebMvcConfigurer` 并关闭 `framework.web.cors.enabled` |
| 日志输出到 ELK | 在 logback 增加 Logstash/JSON encoder，保留 MDC 的 `traceId` |
| 修改日志保存策略 | 直接编辑项目内的 `logback-spring.xml`；Starter 不强制日志配置 |

`traceIdFilter` 按**名字**而不是按类型让位。它的返回类型是 `FilterRegistrationBean`，若按类型匹配，业务只要注册任意其它 `FilterRegistrationBean` 就会让它静默失效——追踪过滤器会无声消失。

## 8. 已知边界

- 要求 Java 17+ 与 Spring Boot 3.2+（`jakarta.*` 命名空间）。**不支持 Spring Boot 2.x**；仍在 2.x 的项目请使用 1.0.x 版本线。
- 分页集成依赖 Spring Data `Page/Pageable`，未引入 JPA 或 MyBatis；使用 MyBatis 时可用 `PageUtils.of(list, total, query)` 组装结果。
- Redis 封装只覆盖常用子集；高级命令通过 `RedisUtils.getTemplate()` 使用原生模板。
- `CacheService` 只提供 JSON 对象缓存的最小契约；`getOrLoad` 的“只加载一次”只保证**单个 JVM 内**成立，
  多实例仍可能各自加载一次。框架不提供 Caffeine / 二级缓存，热点 key 场景请自定义 `CacheService` 实现。
- `framework-test` 的 `@FrameworkRedisTest` 需要可用的 Docker（本机或 CI）；检测不到 Docker 时默认自动跳过。设置系统属性 `-Dframework.test.redis.require-docker=true` 后（自带 CI 在 `docker info` 预检后会设置）缺失 Docker 将直接使构建失败而不是跳过。默认镜像为 `redis:7-alpine`，可用系统属性 `framework.test.redis.image` 覆盖。
- 出站 HTTP 脱敏日志只覆盖通过注入的 `HttpClient` Bean 发起的调用（开启 `framework.http.logging.enabled` 时由 `SanitizedHttpClient` 包装）；`HttpUtils` 不传 client 的重载使用内部 `defaultClient()`，不经过包装；只结构化记录 JSON 与 `x-www-form-urlencoded` 类型的 body，其它类型只记占位；超过 `max-body-length` 整体不记录；不覆盖 RestTemplate / WebClient / OkHttp。
- `RequestLock` 不是可重入锁，也不自动续期，不适用于需要强互斥且执行时间不可预估的长任务。key 使用带版本前缀的 `v2` SHA-256 格式；`@RequestLock.delimiter` 仅为源码兼容保留。
- **滚动升级与 v2 锁 key**：旧实例写 `prefix:Class.method:name=value...`，新实例写 `prefix:v2:Class.method:<sha256>`，两者不会争用同一个 key，因此在重叠期间重复提交可能漏过互斥。该窗口由锁 TTL（默认 5 秒，`@RequestLock.expire`）限定，实践建议：把单个锁 TTL 保持较短、替换实例前先排空在途请求，或接受升级期间极短的互斥空窗。不要为了“熬过”发布而把 TTL 拉长——长 TTL 才是节点持锁宕机时真正造成互斥缺口的原因。
- JWT 不包含刷新/吊销，Redis 不包含连接重试/熔断；示例不包含数据库访问层。
- 证件工具只覆盖“结构化证件”：`IdCardUtils` 支持居民身份证（15/18 位）与港澳台居民居住证（18 位，地址码 81/82/83）——它们共用 GB 11643 结构与 MOD 11-2 校验位。护照、通行证等没有校验位、也没有内嵌生日与性别的证件不在 `IdCardUtils` 范围内；`PassportUtils` 仅做护照号的格式与字符集校验，**不能**核验真伪。证件真实性必须由第三方实名核验接口保证。
- 升到 Spring Boot 4 需要额外处理 Jackson 3（包名 `com.fasterxml.jackson.*` → `tools.jackson.*`，且异常改为 unchecked）：受影响的只有 `LogSanitizer` 与 `RedisUtils` 两个文件；其余代码只用 `jakarta.*`，而 3 与 4 共用同一命名空间。
- SM3 使用 BouncyCastle。`bcprov-jdk18on` 在 `framework-core` 中保持 `optional`，以免强制所有库消费者引入；但根 POM 已管理其版本，且 **`application` 与独立项目模板都显式声明了它**，因此从基座复制或生成的项目开箱即可用 `HashUtils.sm3Hex(...)`。只有直接把 `framework-core` 当纯工具库使用（例如只依赖该 jar 的定时任务）才需自行声明。SHA-256 / SHA-512 / HMAC-SHA256 无需额外依赖。
- `@ApiLog` 解析的是**最具体方法**，因此在 JDK 动态代理（`proxy-target-class=false`）下写在实现类方法上的注解仍然生效。

### 运行时端点

`application` 依赖 `spring-boot-starter-actuator` 并生成构建元数据（`build-info` 目标）。暴露范围刻意收窄：

- `GET /actuator/health` —— 聚合状态；开启探针后同时提供 `/actuator/health/liveness` 与 `/actuator/health/readiness`，供容器编排使用。
- `GET /actuator/info` —— 仅 `app`（来自 `info.*`）、`build`（制品/版本/时间）与 `java`（JVM）；`os` 关闭以减小载荷。
- 其余端点保持关闭：`env`、`beans`、`configprops`、`mappings` 不暴露，且 `show-details=never`，调用方无法据此推断内部拓扑。
- 可选 `openapi` Maven profile 引入 springdoc（`/v3/api-docs`、`/swagger-ui/index.html`）；默认关闭，保持依赖面最小。

## 9. 测试策略

- 纯工具用标准向量与边界输入测试（如 SM3/SHA/HMAC 标准摘要、AES-GCM 篡改、严格日期、身份证校验位）。
- Starter 用 JUnit 5 + Mockito 测试 Spring 行为边界；统一异常处理用独立 MockMvc 验证真实状态码与响应结构。
- 示例工程用 `@SpringBootTest` + MockMvc 验证自动装配、过滤器、切面、异常处理、JWT 开关的真实组合，并捕获日志断言未出现原始密码/令牌。
- `framework-test` 提供 `@FrameworkRedisTest`（Testcontainers 真实 Redis，无 Docker 时默认跳过，`require-docker=true` 时强制失败）与 `JwtTestFactory`（随机密钥的测试 JWT 工厂）；`examples/demo-app` 中的用例同时作为脚手架模板的测试样例。
- 出站 HTTP 脱敏日志用本地 `com.sun.net.httpserver.HttpServer` 与 Logback `ListAppender` 捕获日志，断言原始密码/令牌不出现，同时验证请求体原样送达服务端、响应未被修改、异步与失败路径。
- 非 Web 启动由 `NonWebAutoConfigurationTest` 证明：用 `FilteredClassLoader` 隐藏 `org.springframework.web` / `jakarta.servlet` / `jakarta.validation` / `org.aspectj` / `org.springframework.data.redis` 后，核心自动装配上下文仍可启动。
- 每次 push 在 GitHub Actions 的 JDK 17/21 矩阵上执行带 JaCoCo 的 `./mvnw -B clean verify`（Redis 测试通过 `require-docker=true` 强制运行），随后用 `bash scripts/verify-coverage.sh` 校验收行/分支门槛（core 90%/80%、starter 85%/75%、application 85%/60%、总计 85%/75%）。
- 脚手架脚本通过生成 `order-service` 并运行其测试完成验证。

## 10. 脚手架中的 MapStruct 与 Lombok

- 只引入脚手架 POM 模板与 `examples/demo-app`，`framework-core` / `framework-spring-boot-starter` 不依赖它们；生成项目的业务映射用 MapStruct，`BeanUtils.copyProperties` 类助手仍是否决项。
- 版本：MapStruct `1.6.3`（最新 `1.7.0` 刚发布且已有相对 1.6.3 的回归，待补丁版本后再升级）；Lombok 由 Spring Boot BOM 管理（3.5.16 为 `1.18.46`）；`lombok-mapstruct-binding` `0.2.0`。
- 依赖：`org.mapstruct:mapstruct` 为普通 compile 依赖；`org.projectlombok:lombok` 标 `optional` 并由 `spring-boot-maven-plugin` 排除出可执行 jar；`mapstruct-processor` 只放在 `maven-compiler-plugin` 的 `annotationProcessorPaths` 中，不进入运行时类路径。
- 根 POM 中的处理器顺序为 **lombok → lombok-mapstruct-binding → mapstruct-processor → spring-boot-configuration-processor**，否则 MapStruct 在编译期看不到 Lombok 生成的 getter/setter，`@ConfigurationProperties` 元数据也不会生成。配置 `annotationProcessorPaths` 后 javac 只运行其中列出的处理器；模块若重复声明会**替换**父级列表，因此新增处理器应加到根 POM。
- 示例：`EchoView`（Lombok `@Getter` / `@Setter`）与 `EchoMapper`（`@Mapper(componentModel = "spring")`），`EchoMapperIntegrationTest` 验证生成的 Mapper Bean 可注入、映射正确且不包含 `password` / `token`。`@Builder` 等其它 Lombok 写法依赖同一个 binding，不在示例范围内。
- 生成的脚手架项目不需要额外步骤即可编译 `@Mapper`；不需要 MapStruct / Lombok 的项目删除对应依赖、`annotationProcessorPaths` 与示例 Mapper 即可。

## 11. 出站 HTTP 请求/响应脱敏日志

- 决策：采用 **Bean + 包装 JDK `HttpClient`**（`SanitizedHttpClient extends HttpClient`），而不是切面或 Servlet 过滤器。`HttpUtils` 是静态方法、JDK `HttpClient` 不是 Spring 代理，Spring AOP 拦截不到；入站 Controller 的脱敏日志已由 `@ApiLog` + `LogSanitizer` 覆盖。包装器由自动装配在 `framework.http.logging.enabled=true` 时注册为 `HttpClient` Bean，默认关闭时返回普通客户端，业务自定义的 `HttpClient` Bean 仍可覆盖。
- 脱敏复用 starter 的 `LogSanitizer`：`sanitizeJson` 解析后按字段名递归脱敏，`sanitizeForm` 解析表单并按参数名脱敏，`sanitizeQuery` 对 URI query 的参数名脱敏；解析失败只输出占位符，不回显原文。`framework-core` 仍不依赖 Jackson / Spring。
- 捕获方式：请求体通过包装 `BodyPublisher` 旁路复制字节（`HttpRequest.newBuilder(request, filter).method(method, tee)`），响应体通过包装 `BodySubscriber` 在 `onNext` 中用 `duplicate()` 复制，不消费、不修改原始缓冲区；`send` 与 `sendAsync` 都支持。
- 安全规则：只记录 `application/json`（含 `+json`）和 `application/x-www-form-urlencoded`；body 超过 `max-body-length` 整体放弃（`[body too large: >N bytes]`），不先截断再脱敏；损坏 JSON 记 `[unparseable json, length=N]`；非结构化 body 记 `[content-type=..., body not logged]`；请求/响应头默认不记录，`log-headers=true` 时 `Authorization`、`Cookie`、`Set-Cookie`、`*token*` 等敏感头替换为 `***`；出错只记异常摘要，不含 body；日志构建失败不影响调用与返回结果。
- 配置：`framework.http.logging.enabled`（默认 false）、`log-headers`（默认 false）、`log-request-body` / `log-response-body`（默认 true）、`max-body-length`（默认 2048 字节，必须大于 0）。
- 边界：只覆盖注入的 `HttpClient` Bean；`HttpUtils.get(url)` / `postJson(url, body)` / `postForm(url, form)` 无 client 重载内部使用 `HttpUtils.defaultClient()`，不经过包装；RestTemplate、WebClient、OkHttp 不覆盖。

## 12. 依赖治理（3.1.0）

- `framework-spring-boot-starter` 中 `spring-boot-starter-web`、`spring-boot-starter-validation`、`spring-boot-starter-aop`、`spring-boot-starter-data-redis` 已改为 `optional`，不再强制传递给使用方；JJWT（含运行期 `jjwt-jackson` 带来的 Jackson）与 `framework-core` 仍随 Starter 传递。
- **影响说明**：升级到 3.1.0 后，使用下列能力的项目必须显式声明对应 starter（`examples/demo-app` 与 `scripts/templates/pom.xml.tpl` 已全部声明，生成项目开箱即用）：
  - Web 统一响应、`GlobalExceptionHandler` / `ValidationExceptionHandler` 校验异常处理、CORS、TraceId 过滤器、`LogSanitizer` / `@ApiLog` / 出站 HTTP 脱敏日志：`spring-boot-starter-web`；
  - `@InArray` / `@IdCardValid` / `ValidationUtils` / `ValidationExceptionHandler`：`spring-boot-starter-validation`；
  - `@ApiLog` / `@RequestLock` 切面：`spring-boot-starter-aop`；
  - `RedisUtils` / `CacheService` / `@RequestLock`：`spring-boot-starter-data-redis`。
- 非 Web 应用（定时任务、批处理等）只引入 Starter 即可启动；自动装配拆分为 8 个条件配置类（第 3 节），缺少上述依赖时安静跳过 Web、日志脱敏、校验、Redis、锁等 Bean，核心的 `HttpClient`、`MdcTaskDecorator`、`JsonUtils` 仍可用（Jackson 由 `jjwt-jackson` 传递）。`FrameworkAutoConfigurationTest` 与 `NonWebAutoConfigurationTest` 覆盖了条件装配与非 Web 启动。
- 这是**依赖层面的兼容性变化**（源码 API 不变，但升级方需补声明自己实际使用的 starter），发布 3.1.0 时应在发布说明中列为迁移项。
