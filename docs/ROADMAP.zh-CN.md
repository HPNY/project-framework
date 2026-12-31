# 路线图

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

已完成的能力见 [README](../README.zh-CN.md)。本文件只记录**尚未完成**的改进项。

## P1 — 本轮已完成

两项均已评审并落地。

### 1. `DateTimeUtils` 契约统一为「抛异常 + 具体信息」

| 方法 | 修改前 | 修改后 |
| --- | --- | --- |
| `age(birthDate, onDate)` | null 入参返回 `null`；倒序提示笼统 | null → `NullPointerException`（消息指明参数名）；倒序 → `IllegalArgumentException`（带上两个日期）；返回类型 `Integer` → `int` |
| `daysInclusive(start, end)` | `end < start` 静默返回 `0` | 抛 `IllegalArgumentException`，消息带上两个日期 |
| `fullWeeks` | 继承静默 `0` | 经 `daysInclusive` 抛同样的异常 |
| `format(date, pattern)` | `date == null` 时跳过 pattern 校验 | **先**校验 pattern，再判断值是否为 null；pattern 合法时 null 仍返回 `null` |

刻意保留：`parseDate` / `parseDateTime` 对空白输入仍返回 `null`。这是文档化的契约（"无值"而非"错值"），
不是静默失败；改动它会破坏所有 `if (parsed != null)` 形式的调用方。

**破坏性变更**：`age` 改为返回 `int` 并在 null / 倒序时抛异常；`daysInclusive` 倒序时抛异常。
需要升大版本。

### 2. `@ConditionalOnBean` 装配链——必需协作者改为快速失败

`LogSanitizer` 不再有 `@ConditionalOnBean(ObjectMapper.class)`，`ApiLogAspect` 不再有
`@ConditionalOnBean(LogSanitizer.class)`。两者都把协作者作为必需参数，缺失时上下文带清晰原因失败，
而不是静默关闭访问日志。

`RedisUtils` 与 `RequestLockAspect` **保留** `@ConditionalOnBean(StringRedisTemplate.class)`——
这个条件是有意的，因为 Redis 确实是可选的。现在的判断标准只有一条：*没有它框架还能正常工作吗？*
能 → 条件装配；不能 → 必需依赖。

## 对「外部评审建议」的处理决定

外部评审提出了一批补充建议，逐条结论如下：

| 建议 | 结论 | 理由 |
| --- | --- | --- |
| 自建 `StringUtils` | **不做** | Java 17 已有 `isBlank` / `strip` / `repeat`；starter 侧直接用 Spring 的 `StringUtils`；`framework-core` 按定位不引入 Spring。只写文档约定，不新增代码。 |
| 自建 `CollectionUtils` | **不做** | `Collection.isEmpty()` 配合 Stream API 已覆盖分组、交并差。理由同上。 |
| `BeanUtils.copyProperties` | **明确劝阻** | 反射拷贝性能差、字段名/类型不匹配时静默跳过、且是浅拷贝。改为在文档里引导：字段少手写 setter，字段多上 MapStruct。 |
| `BeanMapUtils` 性能边界 | **已做** | 实测并修复，见下。 |
| `IOUtils`（流拷贝、限长读取、静默关闭） | **已完成** | 纯 Java、零依赖，且是真实缺口（限长读取是防 OOM 的护栏）。 |
| `ResourceUtils`（读 classpath 资源） | **已完成** | 纯 Java、零依赖，与 `IOUtils` 配套。 |
| `SystemUtils`（PID、JVM、CPU、堆、本机 IP） | **已完成** | 纯 Java、零依赖，诊断与健康检查有用。 |
| `JsonUtils`（统一 `ObjectMapper`） | **已完成** | starter 侧。必须复用与 `RedisUtils` **同一个注入的 `ObjectMapper`**，否则缓存数据的写入与读取可能用不同的序列化配置。 |
| `ValidationUtils`（手动校验 → `BusinessException`） | **已完成** | starter 侧。补充分组校验与编程式校验，并把 `ConstraintViolation` 转成统一错误信封。 |
| `HttpUtils` | **已完成** | 决定：用 JDK `java.net.http.HttpClient`，零新依赖。已在 `framework-core` 实现，连接超时 3 秒 / 请求超时 10 秒、不跟随重定向、不自动重试，`sendWithRetry` 仅允许幂等方法。熔断与请求/响应脱敏不在此处——前者属于弹性库，后者属于 starter 的 `LogSanitizer`。 |
| 在 `RedisUtils` 之上抽象 `CacheService` | **P2** | 架构级改动：接口边界、是否引入 Caffeine、与 `RedisUtils` 的关系。 |
| `framework-test` 模块 | **P2** | 结构性新增：独立模块还是 test-jar，Testcontainers 是否作为可选依赖。 |
| MapStruct 集成 | **P2** | 需决定是提供示例工程，还是接入脚手架模板。 |

### `BeanMapUtils`——先实测，再修复

写性能边界时实测了反射路径，结果不是"慢"而是**真有问题**：

| | 修复前 | 修复后 |
| --- | --- | --- |
| `beanToMap`（5 个属性） | **131 526 ns/op** | **173 ns/op** |
| 手写等价实现 | 64 ns/op | 64 ns/op |
| 差距 | **慢 2065 倍** | **慢 2.7 倍** |

根因：`Introspector.getBeanInfo` 在**每次调用**都重新内省类，且 `setAccessible` 每次读取都执行。
改为 `ClassValue<PropertyDescriptor[]>` 缓存，并在缓存构建阶段一次性开放访问权限。
实测数据与选型引导已写入 javadoc。

## P2 — 低风险增强

### 基础数据类型操作（待补）

来自外部评审。候选：

- 数值显式格式化（千分位、百分比、科学计数法开关）——`BigDecimalUtils` 目前只覆盖运算；
- 业务错误码双向转换（`code -> enum`），目前只有 `enum -> code`；
- 宽容的布尔/字符串解析（`"1"` / `"Y"` / `"true"`）。

### 反射与 Bean 处理

已完成：`BeanMapUtils`。

候选：

- 字段注解扫描（按注解收集属性名与值），供审计 diff、动态查询使用；
- 深度属性比较，用于"变更前后差异"场景。

说明：`copyProperties` 类助手**明确不规划**，理由见上方决定表。

### 文件与 IO

已完成：`FileUtils`。

候选：

- 大文件流式处理（当前 `readBytes` 会整文件载入内存）；
- CSV 读写，配合导出场景；
- 压缩与解包（zip 上传/下载）。

### 可观测性与性能

- **`ApiLogAspect` 日志级别可调**：成功路径固定 INFO，且 `logArgs` / `logResult` 默认 true，每个请求要付两次全量 Jackson 序列化加一次脱敏树遍历。建议支持按接口降到 DEBUG，或提供全局采样。
- **MDC 跨线程池透传**：`TraceIdFilter` 只覆盖 servlet 线程，`@Async` / `CompletableFuture` 里 traceId 会丢。可提供 `TaskDecorator`。
- **`LogSanitizer` 双重序列化**：先 `valueToTree` 再 `writeValueAsString`，等于序列化两次；`MAX_NODES` 只限制遍历节点数，不限制最终字符串大小。

### Redis 封装

- `hGet` / `hGetAll` 的返回类型应收窄为 `String` / `Map<String,String>`，与 `StringRedisTemplate` 的契约一致；
- `getObject` / `getList` 增加显式的"失败即删除"选项，避免单条坏 key 造成持续 500。

### 安全

- `CorsConfig` 只拦字面 `"*"`；`allowed-origin-patterns: ["https://*.example.com"]` 配合 `allow-credentials=true` 仍能通过校验，语义上等于任意子域可携带凭证；
- `JwtService` 不支持 `kid` 与密钥轮换，轮换会让所有人重新登录，滚动发布期间还可能出现 401 抖动；
- 完整的请求签名方案（排序、拼规范串、签名、验签），建立在已有 HMAC 原语之上。

### 测试与文档

- `examples/demo-app` 目前只演示了日志、异常与分页；三个最有卖点的能力（`RedisUtils`、`@RequestLock`、`JwtService`）没有可 curl 的端点，测试里也只断言 Bean 存在；
- `docs/` 与 README 已双语，后续每新增一页都要写两遍。

### 依赖治理

- `framework-spring-boot-starter` 把 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis` 都作为**强制**传递依赖，非 Web / 无 Redis 的应用会被一并拖入。改为 `optional` 需要评估对现有使用方的影响。

## 本轮已完成

外部评审中五项低风险工具已实现并补齐测试：

| 类 | 模块 | API |
| --- | --- | --- |
| `IOUtils` | core | `copy(InputStream, OutputStream)`、`copy(InputStream, OutputStream, long limit)`、`readBytes(InputStream)`、`readBytes(InputStream, int maxBytes)`、`readText(InputStream)`、`closeQuietly(Closeable)` |
| `ResourceUtils` | core | `readBytes(String classpath)`、`readText(String classpath)`、`exists(String classpath)`、`toUri(String classpath)` |
| `SystemUtils` | core | `pid()`、`javaVersion()`、`jvmName()`、`osName()`、`availableProcessors()`、`usedHeapBytes()`、`maxHeapBytes()`、`uptimeMillis()`、`localIp()` |
| `JsonUtils` | starter | `toJson(Object)`、`fromJson(String, Class<T>)`、`fromJsonToList(String, Class<T>)`、`convert(Object, Class<T>)`——复用注入的 `ObjectMapper` |
| `ValidationUtils` | starter | `validate(Object)`、`validate(Object, Class<?>... groups)`、`violations(Object)`——抛携带已格式化校验信息的 `BusinessException` |

两个 starter 新增项在自动装配里都作为**必需**协作者注册（缺失时快速失败），这正是被延后的那个 P1 项想迁移到的写法。

## 已完成（近期）

| 项 | 落点 |
| --- | --- |
| Maven Wrapper | `mvnw` / `.mvn/wrapper`，锁定 Maven 3.9.9 |
| GitHub Actions 矩阵 | JDK 17/21，`./mvnw -B clean verify` |
| 双语 README 与 docs | 英文主版 + `.zh-CN.md` 译本 |
| 406 / 413 / 503 语义 | `GlobalExceptionHandler` + `CommonErrorCode` |
| `traceIdFilter` 可覆盖 | `@ConditionalOnMissingBean(name = "traceIdFilter")` |
| Unicode 空白 | `CharUtils`（U+3000 / U+00A0） |
| `HashUtils` 二进制重载 | `byte[]` 重载 + null 语义统一 |
| `formatter` 缓存 | `DateTimeUtils.FORMATTER_CACHE` |
| Bean / 文件 / 随机串 | `BeanMapUtils` / `FileUtils` / `RandomStringUtils` |
| 声明式校验 | `@InArray` / `@IdCardValid` |
| 响应脱敏 | `@Masked` + `MaskType` |
| `BeanMapUtils` 性能修复 | `ClassValue` 缓存，2065× → 2.7× |
| HTTP 客户端 | `HttpUtils` / `HttpResult` / `HttpTransportException` + `framework.http.*` |
| `DateTimeUtils` 契约统一 | `age` 返回 `int` 并在 null / 倒序时抛异常；`daysInclusive` 倒序抛异常；`format` 先校验 pattern |
| 装配链加固 | 必需协作者改为必需参数，缺失时快速失败 |
| 流 IO、classpath 资源、系统信息 | `IOUtils` / `ResourceUtils` / `SystemUtils` |
| 统一 JSON 入口 | `JsonUtils`（复用注入的 `ObjectMapper`） |
| 编程式校验 | `ValidationUtils`（支持分组） |

## 版本升级提示

升级到 Spring Boot 4 的额外工作量已评估：只有 `LogSanitizer` 与 `RedisUtils` 需要适配 Jackson 3
（包名 `com.fasterxml.jackson.*` → `tools.jackson.*`，异常改为 unchecked）；其余代码只用 `jakarta.*`，
3 与 4 共用同一命名空间。详见 [ARCHITECTURE.zh-CN.md](ARCHITECTURE.zh-CN.md) 的已知边界。
