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

## 可直接实施（无需决策）

- [ ] **基础数据类型辅助**
  - 数值格式化（千分位、百分比、科学计数法开关）——`BigDecimalUtils` 目前只做运算；
  - 业务错误码双向转换（`code -> enum`），目前只有 `enum -> code`；
  - 宽容的布尔/字符串解析（`"1"` / `"Y"` / `"true"`）。
  - 完成标准：辅助方法齐备且有边界测试；`code -> enum` 明确处理未知 code 的情况。

- [ ] **`BeanMapUtils` 之外的反射/Bean 工具**
  - 字段注解扫描（按注解收集属性名与值），供审计 diff、动态查询使用；
  - 深度属性比较，用于「变更前后差异」报表。
  - 完成标准：两者都能处理嵌套 Bean，并有负向测试（循环引用、null、类型不匹配）。
  - 注意：`copyProperties` 类助手继续**否决**，见下文。

- [ ] **`FileUtils` 之外的文件与 IO**
  - 大文件流式处理（当前 `readBytes` 会整文件载入内存）；
  - CSV 读写，服务于导出场景；
  - 压缩与解包（zip 上传/下载）。
  - 完成标准：大文件走流式路径；CSV 能正确round-trip 引号、内嵌逗号与 CRLF。

- [ ] **可观测性与性能**
  - `ApiLogAspect` 的成功路径日志级别可配（当前固定 INFO，而 `logArgs`/`logResult` 默认 true，
    每个请求要付两次全量 Jackson 序列化）；
  - MDC 跨线程池透传（`TaskDecorator`），让 `@Async` 保留 `traceId`；
  - 去掉 `LogSanitizer` 的双重序列化（先 `valueToTree` 再 `writeValueAsString`），并限制最终字符串
    大小而不只是节点数。
  - 完成标准：日志级别可按接口配置；异步测试证明 `traceId` 不丢；脱敏器不再序列化两次。

- [ ] **Redis 封装打磨**
  - `hGet` / `hGetAll` 返回类型从 `Object` / `Map<Object,Object>` 收窄为 `String` /
    `Map<String,String>`；
  - `getObject` / `getList` 增加显式的「失败即删除」选项，避免单条坏 key 造成持续 500。
  - 完成标准：签名与 `StringRedisTemplate` 对齐；有测试证明脏数据会被清除并返回 `null`。

- [ ] **安全后续**
  - `CorsConfig` 目前只拦字面 `"*"`，需同时拦「通配符模式 + `allow-credentials=true`」的组合；
  - `JwtService` 没有 `kid` / 密钥轮换，需设计并实现平滑轮换；
  - 建立在 `HashUtils` 之上的完整请求签名流程（排序、规范串、签名、验签）。
  - 完成标准：有测试证明「通配符子域 + 凭证」在启动时被拒；轮换期间旧 token 仍可用；
    签名有往返测试。

- [ ] **示例与文档**
  - `examples/demo-app` 增加 `RedisUtils`、`@RequestLock`、`JwtService` 的可 curl 端点
    （目前只演示了日志、异常与分页）；
  - 新增页面时保持双语文档同步。
  - 完成标准：三项能力都有端点与集成测试，README 有对应说明。

- [ ] **依赖治理**
  - `framework-spring-boot-starter` 把 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis`
    强制传递给每个使用方。先评估影响，再把可选的改为 `optional`。
  - 完成标准：给出影响说明（使用方会受何影响）、完成标记，并有测试证明非 Web 应用不依赖它们也能启动。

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

## 版本说明

- **3.0.0**（已发布）包含 `DateTimeUtils` 的破坏性契约变更与快速失败的自动装配；除「缓存抽象」「测试支持」
  「映射与 Lombok」「出站 HTTP 脱敏」外的上述「已完成」均属于它。
- **3.1.0**（计划）承载上面未勾选的非破坏性事项，以及已完成的「缓存抽象」「测试支持」「映射与 Lombok」
  「出站 HTTP 脱敏」（3.0.0 之后合入）。
- 升级到 Spring Boot 4 仍是独立决策：只有 `LogSanitizer` 与 `RedisUtils` 需要适配 Jackson 3；
  其余代码只用 `jakarta.*`，而 3 与 4 共用同一命名空间。
