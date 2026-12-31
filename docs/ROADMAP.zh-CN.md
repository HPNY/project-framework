# 路线图 —— 跨会话任务清单

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

> **本文件是本仓库的任务清单，每次新会话开始时先读它。**
> 每个条目都带勾选框和「完成标准」，便于不依赖历史上下文直接接手。

## 怎么读这份清单

- `- [ ]` 未完成，`- [x]` 已完成。**没有构建通过 + 证明它的测试，不要勾选。**
- **需决策** —— 卡点是产品/设计取舍而不是代码，动手前先问。
- **已否决** —— 结论已经做过，没有新证据不要重开。
- README 里的测试数必须与实际一致（`framework-core` / `framework-spring-boot-starter` / `examples/demo-app`）。

当前发布目标：下列未勾选项默认进入 **3.1.0**（非破坏性），另有标注的除外。

## 已否决 —— 没有新证据不要重开

- [x] **不自建 `StringUtils`** —— Java 17 已有 `isBlank` / `strip` / `repeat`；starter 直接用 Spring 的
  `StringUtils`；`framework-core` 必须保持与 Spring 无关。
- [x] **不自建 `CollectionUtils`** —— `Collection.isEmpty()` 加 Stream API 已覆盖分组、交并差。
- [x] **不提供 `BeanUtils.copyProperties`** —— 反射慢、字段名/类型不匹配时静默跳过、且是浅拷贝。
  改为文档引导：字段少手写 setter，字段多上 MapStruct。
- [x] **不引入 Hutool-all** —— 其默认行为与本框架的安全边界冲突（无 MD5、AES-GCM 不用固定 IV、
  严格日期解析）。

## 已完成

### P1 —— 已完成

- [x] **`DateTimeUtils` 契约统一为抛异常并带具体信息** —— `age` 返回 `int` 并在 null / 倒序时抛异常；
  `daysInclusive` 倒序抛异常；`format` 先校验 pattern 再判断值是否为 null。
  `parseDate` / `parseDateTime` 对空白输入仍返回 `null`，这是刻意保留。
- [x] **`@ConditionalOnBean` 装配链加固** —— `LogSanitizer` 与 `ApiLogAspect` 把必需协作者作为必需
  参数，缺失时快速失败；`RedisUtils` / `RequestLockAspect` 保留条件装配，因为 Redis 确实是可选的。

### 工具类 —— 已完成

- [x] Bean ↔ Map 互转：`BeanMapUtils`（含性能修复：131 526 → 173 ns/op，2065× → 2.7×）
- [x] 文件读写与 Base64：`FileUtils`
- [x] 流 IO、classpath 资源、系统信息：`IOUtils` / `ResourceUtils` / `SystemUtils`
- [x] JSON 统一入口：`JsonUtils`
- [x] 带分组的编程式校验：`ValidationUtils`
- [x] HTTP 客户端：`HttpUtils` / `HttpResult` / `HttpTransportException` + `framework.http.*`
- [x] 声明式校验：`@InArray` / `@IdCardValid`
- [x] 响应脱敏：`@Masked` + `MaskType`
- [x] Unicode 空白处理：`CharUtils`（U+3000 / U+00A0）
- [x] 摘要二进制重载与 null 契约统一：`HashUtils`
- [x] 格式化器缓存：`DateTimeUtils.FORMATTER_CACHE`

### 工程 —— 已完成

- [x] Maven Wrapper（`mvnw`，`only-script`，锁定 Maven 3.9.9）
- [x] GitHub Actions 矩阵（JDK 17/21）执行 `./mvnw -B -ntp clean verify`
- [x] 双语文档：README、ARCHITECTURE、SECURITY、ROADMAP（英文主版 + `.zh-CN.md`）
- [x] `GlobalExceptionHandler` 的 406 / 413 / 503 语义与对应错误码
- [x] `traceIdFilter` 可通过 `@ConditionalOnMissingBean(name = "traceIdFilter")` 覆盖
- [x] 依赖升级：Spring Boot 3.5.16 / Java 17、`bcprov-jdk18on` 1.78.1（`optional`）

### 缓存抽象 —— 已完成

- [x] **`RedisUtils` 之上的 `CacheService` 抽象** —— 接口只保留 `get` / `put` / `evict` / `getOrLoad`；
  接口放 `framework-core`（纯 Java），实现 `RedisCacheService` 放 starter；不引入 Caffeine / 二级缓存
  （需要时以自定义 `CacheService` Bean 扩展）；`RedisUtils` 继续公开，作为 Hash/List/Set/ZSet 与
  `getTemplate()` 的底层入口，业务对象缓存优先用 `CacheService`。`getOrLoad` 的「只加载一次」是单 JVM
  内的 single-flight 保证；坏 JSON 会删除并按未命中重新加载。测试覆盖 TTL 透传、并发只加载一次、
  null / 异常不缓存、坏 JSON 自愈、自动装配条件与覆盖。

### 测试支持 —— 已完成

- [x] **`framework-test` 模块** —— 采用独立 Maven 模块而不是 starter 的 `test-jar`：test-jar 会把
  starter 的内部测试类全部导出为 API，且其 test scope 依赖不会传递给使用方（JUnit / Spring Boot Test /
  Testcontainers 都要自行补齐并对齐版本）。独立模块以 `test` scope 引入，依赖随模块传递且不影响生产包。
  Testcontainers 是 `framework-test` 的普通依赖（非 `optional`），保证 `@FrameworkRedisTest` 开箱即用；
  检测不到 Docker 时相关测试自动跳过而非失败，CI 的 `ubuntu-latest` 自带 Docker 会实际运行。模块提供
  `@FrameworkRedisTest`（默认 `redis:7-alpine`，可用 `-Dframework.test.redis.image` 覆盖，经
  `@ServiceConnection` 自动连接真实 Redis）与 `JwtTestFactory`（随机 32 字节密钥的
  `JwtProperties` / `JwtService`），`examples/demo-app` 中有示例，脚手架 POM 模板已加入
  `framework-test`。本地提交时无 Docker，2 个 Redis 示例测试自动跳过；其余测试与配置注册测试通过。

### 映射与 Lombok —— 已完成

- [x] **MapStruct 集成** —— 接入脚手架 POM 模板 `scripts/templates/pom.xml.tpl`（`examples/demo-app` 同步示例与
  测试），不单设示例模块；MapStruct 固定 `1.6.3`（最新 `1.7.0` 刚发布且已有回归，暂缓），Lombok 用
  Spring Boot BOM 管理的 `1.18.46`，`lombok-mapstruct-binding` `0.2.0`；`mapstruct` 为普通 compile 依赖，
  `lombok` 标 `optional` 并由 `spring-boot-maven-plugin` 排除出可执行 jar，`mapstruct-processor` 只在
  `annotationProcessorPaths` 中且顺序为 lombok → lombok-mapstruct-binding → mapstruct-processor。
  示例 `EchoView`（Lombok）+ `EchoMapper`（`@Mapper(componentModel = "spring")`）+
  `EchoMapperIntegrationTest`；实测生成的新项目无需额外步骤即可编译并运行测试，详见
  `docs/ARCHITECTURE.*` 第 10 节。

### 出站 HTTP 脱敏 —— 已完成

- [x] **HTTP 请求/响应脱敏** —— 采用 Bean + 包装 JDK `HttpClient`：`SanitizedHttpClient` 在
  `framework.http.logging.enabled=true` 时由自动装配注册为 `HttpClient` Bean（默认关闭，业务自定义
  Bean 仍可覆盖），复用 starter 的 `LogSanitizer`（新增 `sanitizeJson` / `sanitizeForm` /
  `sanitizeQuery`）。只记录 JSON 与 `x-www-form-urlencoded` body，超过 `max-body-length` 整体放弃，
  请求/响应头默认不记录，敏感头替换为 `***`；同步/异步都覆盖，日志失败不影响调用。已用本地
  HttpServer + Logback 捕获日志证明日志中不出现原始密码/令牌（11 个 `SanitizedHttpClientTest` +
  2 个 `LogSanitizerTest` + 2 个自动装配测试）。边界：只覆盖注入的 `HttpClient` Bean，
  `HttpUtils` 不传 client 的重载使用内部 `defaultClient()` 不经过包装。详见 `docs/ARCHITECTURE.*` 第 11 节。

### 八项直接实施事项 —— 已完成

- [x] **基础数据类型辅助** —— `BigDecimalUtils` 新增 `format`（千分位/科学计数法开关，`Locale.ROOT`、HALF_UP）、`formatPercent` 与带分组的 `percentText`；`ErrorCode` 新增 `fromCode`（返回 Optional，未知/null 为空）与 `requireFromCode`（未知抛 `IllegalArgumentException`）；新增 `BooleanUtils.parse`/`parseBoolean`（识别 `1/Y/true/yes/on/t` 与 `0/N/false/no/off/f`，忽略大小写与 Unicode 空白）。
- [x] **反射与 Bean 工具** —— 新增 `AnnotatedFieldUtils`（按字段注解收集「路径→值」，支持嵌套 Bean、集合、Map、数组与父类字段，按对象身份去重处理循环引用/共享引用，null 保留、深度上限 32）与 `BeanDiffUtils`（`Difference(path, before, after)`，`# 路线图 —— 跨会话任务清单

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

> **本文件是本仓库的任务清单，每次新会话开始时先读它。**
> 每个条目都带勾选框和「完成标准」，便于不依赖历史上下文直接接手。

## 怎么读这份清单

- `- [ ]` 未完成，`- [x]` 已完成。**没有构建通过 + 证明它的测试，不要勾选。**
- **需决策** —— 卡点是产品/设计取舍而不是代码，动手前先问。
- **已否决** —— 结论已经做过，没有新证据不要重开。
- README 里的测试数必须与实际一致（`framework-core` / `framework-spring-boot-starter` / `examples/demo-app`）。

当前发布目标：下列未勾选项默认进入 **3.1.0**（非破坏性），另有标注的除外。

## 已否决 —— 没有新证据不要重开

- [x] **不自建 `StringUtils`** —— Java 17 已有 `isBlank` / `strip` / `repeat`；starter 直接用 Spring 的
  `StringUtils`；`framework-core` 必须保持与 Spring 无关。
- [x] **不自建 `CollectionUtils`** —— `Collection.isEmpty()` 加 Stream API 已覆盖分组、交并差。
- [x] **不提供 `BeanUtils.copyProperties`** —— 反射慢、字段名/类型不匹配时静默跳过、且是浅拷贝。
  改为文档引导：字段少手写 setter，字段多上 MapStruct。
- [x] **不引入 Hutool-all** —— 其默认行为与本框架的安全边界冲突（无 MD5、AES-GCM 不用固定 IV、
  严格日期解析）。

## 已完成

### P1 —— 已完成

- [x] **`DateTimeUtils` 契约统一为抛异常并带具体信息** —— `age` 返回 `int` 并在 null / 倒序时抛异常；
  `daysInclusive` 倒序抛异常；`format` 先校验 pattern 再判断值是否为 null。
  `parseDate` / `parseDateTime` 对空白输入仍返回 `null`，这是刻意保留。
- [x] **`@ConditionalOnBean` 装配链加固** —— `LogSanitizer` 与 `ApiLogAspect` 把必需协作者作为必需
  参数，缺失时快速失败；`RedisUtils` / `RequestLockAspect` 保留条件装配，因为 Redis 确实是可选的。

### 工具类 —— 已完成

- [x] Bean ↔ Map 互转：`BeanMapUtils`（含性能修复：131 526 → 173 ns/op，2065× → 2.7×）
- [x] 文件读写与 Base64：`FileUtils`
- [x] 流 IO、classpath 资源、系统信息：`IOUtils` / `ResourceUtils` / `SystemUtils`
- [x] JSON 统一入口：`JsonUtils`
- [x] 带分组的编程式校验：`ValidationUtils`
- [x] HTTP 客户端：`HttpUtils` / `HttpResult` / `HttpTransportException` + `framework.http.*`
- [x] 声明式校验：`@InArray` / `@IdCardValid`
- [x] 响应脱敏：`@Masked` + `MaskType`
- [x] Unicode 空白处理：`CharUtils`（U+3000 / U+00A0）
- [x] 摘要二进制重载与 null 契约统一：`HashUtils`
- [x] 格式化器缓存：`DateTimeUtils.FORMATTER_CACHE`

### 工程 —— 已完成

- [x] Maven Wrapper（`mvnw`，`only-script`，锁定 Maven 3.9.9）
- [x] GitHub Actions 矩阵（JDK 17/21）执行 `./mvnw -B -ntp clean verify`
- [x] 双语文档：README、ARCHITECTURE、SECURITY、ROADMAP（英文主版 + `.zh-CN.md`）
- [x] `GlobalExceptionHandler` 的 406 / 413 / 503 语义与对应错误码
- [x] `traceIdFilter` 可通过 `@ConditionalOnMissingBean(name = "traceIdFilter")` 覆盖
- [x] 依赖升级：Spring Boot 3.5.16 / Java 17、`bcprov-jdk18on` 1.78.1（`optional`）

### 缓存抽象 —— 已完成

- [x] **`RedisUtils` 之上的 `CacheService` 抽象** —— 接口只保留 `get` / `put` / `evict` / `getOrLoad`；
  接口放 `framework-core`（纯 Java），实现 `RedisCacheService` 放 starter；不引入 Caffeine / 二级缓存
  （需要时以自定义 `CacheService` Bean 扩展）；`RedisUtils` 继续公开，作为 Hash/List/Set/ZSet 与
  `getTemplate()` 的底层入口，业务对象缓存优先用 `CacheService`。`getOrLoad` 的「只加载一次」是单 JVM
  内的 single-flight 保证；坏 JSON 会删除并按未命中重新加载。测试覆盖 TTL 透传、并发只加载一次、
  null / 异常不缓存、坏 JSON 自愈、自动装配条件与覆盖。

### 测试支持 —— 已完成

- [x] **`framework-test` 模块** —— 采用独立 Maven 模块而不是 starter 的 `test-jar`：test-jar 会把
  starter 的内部测试类全部导出为 API，且其 test scope 依赖不会传递给使用方（JUnit / Spring Boot Test /
  Testcontainers 都要自行补齐并对齐版本）。独立模块以 `test` scope 引入，依赖随模块传递且不影响生产包。
  Testcontainers 是 `framework-test` 的普通依赖（非 `optional`），保证 `@FrameworkRedisTest` 开箱即用；
  检测不到 Docker 时相关测试自动跳过而非失败，CI 的 `ubuntu-latest` 自带 Docker 会实际运行。模块提供
  `@FrameworkRedisTest`（默认 `redis:7-alpine`，可用 `-Dframework.test.redis.image` 覆盖，经
  `@ServiceConnection` 自动连接真实 Redis）与 `JwtTestFactory`（随机 32 字节密钥的
  `JwtProperties` / `JwtService`），`examples/demo-app` 中有示例，脚手架 POM 模板已加入
  `framework-test`。本地提交时无 Docker，2 个 Redis 示例测试自动跳过；其余测试与配置注册测试通过。

### 映射与 Lombok —— 已完成

- [x] **MapStruct 集成** —— 接入脚手架 POM 模板 `scripts/templates/pom.xml.tpl`（`examples/demo-app` 同步示例与
  测试），不单设示例模块；MapStruct 固定 `1.6.3`（最新 `1.7.0` 刚发布且已有回归，暂缓），Lombok 用
  Spring Boot BOM 管理的 `1.18.46`，`lombok-mapstruct-binding` `0.2.0`；`mapstruct` 为普通 compile 依赖，
  `lombok` 标 `optional` 并由 `spring-boot-maven-plugin` 排除出可执行 jar，`mapstruct-processor` 只在
  `annotationProcessorPaths` 中且顺序为 lombok → lombok-mapstruct-binding → mapstruct-processor。
  示例 `EchoView`（Lombok）+ `EchoMapper`（`@Mapper(componentModel = "spring")`）+
  `EchoMapperIntegrationTest`；实测生成的新项目无需额外步骤即可编译并运行测试，详见
  `docs/ARCHITECTURE.*` 第 10 节。

### 出站 HTTP 脱敏 —— 已完成

- [x] **HTTP 请求/响应脱敏** —— 采用 Bean + 包装 JDK `HttpClient`：`SanitizedHttpClient` 在
  `framework.http.logging.enabled=true` 时由自动装配注册为 `HttpClient` Bean（默认关闭，业务自定义
  Bean 仍可覆盖），复用 starter 的 `LogSanitizer`（新增 `sanitizeJson` / `sanitizeForm` /
  `sanitizeQuery`）。只记录 JSON 与 `x-www-form-urlencoded` body，超过 `max-body-length` 整体放弃，
  请求/响应头默认不记录，敏感头替换为 `***`；同步/异步都覆盖，日志失败不影响调用。已用本地
  HttpServer + Logback 捕获日志证明日志中不出现原始密码/令牌（11 个 `SanitizedHttpClientTest` +
  2 个 `LogSanitizerTest` + 2 个自动装配测试）。边界：只覆盖注入的 `HttpClient` Bean，
  `HttpUtils` 不传 client 的重载使用内部 `defaultClient()` 不经过包装。详见 `docs/ARCHITECTURE.*` 第 11 节。

 根路径，支持 Bean/List/Set/Map/数组；类型不匹配、null/非 null 作为差异返回而非抛异常；循环引用按对象对去重）。
- [x] **文件与 IO** —— `FileUtils` 新增流式 `copy` 重载与 `forEachLine`；新增 `CsvUtils`（UTF-8、CRLF、引号/内嵌逗号/多行字段/双引号转义 round-trip、流式读取、未闭合引号抛 `IOException`）；新增 `ZipUtils`（目录压缩与流式解包，拒绝绝对路径与 Zip Slip）。
- [x] **可观测性与性能** —— `@ApiLog` 新增 `level`（TRACE/DEBUG/INFO/WARN，级别未开启时不执行脱敏序列化）；新增 `MdcTaskDecorator` 并自动装配，demo-app 的 `@Async` 集成测试证明 `traceId` 不丢；`LogSanitizer.sanitize` 改为 `SanitizingJsonGenerator` 单次序列化流式脱敏 + `LimitedWriter` 按字符数限制最终输出。
- [x] **Redis 封装打磨** —— `hGet` 返回 `String`、`hGetAll` 返回 `Map<String,String>`；`getObject`/`getList` 增加 `deleteOnFailure` 重载，反序列化失败时删除坏 key、记录 warn 并返回 `null`，默认行为仍抛异常；测试覆盖脏数据清除。
- [x] **安全后续** —— `CorsConfig` 在 `allow-credentials=true` 时拒绝任何包含 `*` 的来源模式（含通配子域）；`JwtProperties` 增加 `kid` 与 `previous-keys`，`JwtService` 签发携带 kid、按 kid 严格验签、兼容无 kid 历史令牌，轮换期旧令牌仍可用；新增 `RequestSignUtils`（参数排序 + URL 编码规范串 + HMAC-SHA256 签名 + 常量时间验签）并有往返测试。
- [x] **示例与文档** —— `examples/demo-app` 新增 `RedisDemoController`（`POST/GET /api/demo/redis`、`POST /api/demo/lock`）与条件启用的 `JwtDemoController`（`POST /api/demo/jwt/token`、`GET /api/demo/jwt/verify`），以及 Redis/Lock 的 `@FrameworkRedisTest` 集成测试与 JWT 端点集成测试；README 中英文补充 curl 示例并同步全部双语文档。
- [x] **依赖治理** —— starter 的 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis` 改为 `optional`，自动装配拆分为 8 个按 classpath 条件加载的配置类；`examples/demo-app` 与脚手架模板显式声明四个 starter；`NonWebAutoConfigurationTest` 用 `FilteredClassLoader` 隐藏 Web/Validation/AOP/Redis 后证明非 Web 上下文可启动；影响说明见 `docs/ARCHITECTURE.*` 第 12 节（依赖层面的兼容性变化，3.1.0 发布说明需列迁移项）。

## 版本说明

- **3.0.0**（已发布）包含 `DateTimeUtils` 的破坏性契约变更与快速失败的自动装配；除「缓存抽象」「测试支持」
  「映射与 Lombok」「出站 HTTP 脱敏」与「八项直接实施事项」外的上述「已完成」均属于它。
- **3.1.0**（计划）承载 3.0.0 之后合入的全部已完成事项（缓存抽象、测试支持、MapStruct 与 Lombok、出站 HTTP 脱敏、八项直接实施事项）；需在发布说明列为迁移/兼容性变化的有：依赖治理（Starter 的 Web/Validation/AOP/Redis 改为 optional）与 `RedisUtils.hGet`/`hGetAll` 返回类型收窄（`String` / `Map<String,String>`）。
- 升级到 Spring Boot 4 仍是独立决策：只有 `LogSanitizer` 与 `RedisUtils` 需要适配 Jackson 3；
  其余代码只用 `jakarta.*`，而 3 与 4 共用同一命名空间。
