# 路线图

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

已完成的能力见 [README](../README.zh-CN.md)。本文件只记录**尚未完成**的改进项，按优先级分组。

## P1 — 会改变公开行为，需单独评审

### 1. 统一 `DateTimeUtils` 的 null 与边界契约

现状三处不一致：

| 位置 | 现状 | 问题 |
| --- | --- | --- |
| `age(null, x)` | 返回 `null` | 同类 `startOfDay` / `daysInclusive` 都用 `Objects.requireNonNull` 抛异常 |
| `daysInclusive(start, end)`（`end` 早于 `start`） | 静默返回 `0` | 闭区间合法最小值是 1，返回 0 只能意味着参数写反了，却伪装成"零天" |
| `format(date, pattern)`（`date` 为 null） | 跳过 pattern 校验 | 同一方法是否报错取决于无关入参 |

改成抛异常属于**破坏性变更**：现有调用方可能依赖 `age` 返回 null 后自行判空。
建议新增 `ageOrThrow` / `daysInclusiveOrThrow` 等显式命名的方法，把静默版本标记为 `@Deprecated`，下一个大版本再移除。

### 2. 加固 `@ConditionalOnBean` 装配链

`LogSanitizer` 依赖 `@ConditionalOnBean(ObjectMapper.class)`，`ApiLogAspect` 又依赖
`@ConditionalOnBean(LogSanitizer.class)`。Spring Boot 官方不建议在自动配置里用 `@ConditionalOnBean`：
一旦自动配置顺序变化，`logSanitizer` 与 `apiLogAspect` 会**连带静默不创建，且没有任何启动告警**。

建议改为必需构造参数（缺失时启动失败并给出清晰原因），或至少加显式日志。

## P2 — 低风险增强

### 基础数据类型操作（待补）

来自外部评审指出的方向。可考虑：

- 数值与字符串的显式格式化（千分位、百分比、科学计数法开关），`BigDecimalUtils` 目前只覆盖运算；
- 业务错误码与枚举的双向转换（`code -> enum`），目前只有 `enum -> code`；
- 布尔/字符串的宽容解析（`"1"` / `"Y"` / `"true"`）。

### 反射与 Bean 处理（部分已完成）

已完成：`BeanMapUtils`（Bean ↔ Map 互转，含类型转换规则）。

可继续补：

- Bean 属性拷贝（`copyProperties(source, target, ignore...)`），替代各处的逐字段赋值；
- 字段注解扫描（按注解取属性名与值），供审计 diff、动态查询使用；
- 深度属性比较（用于"变更前后差异"）。

### 文件与 IO（部分已完成）

已完成：`FileUtils`（字节/文本读写、Base64 编解码、可读大小）。

可继续补：

- 大文件流式处理（当前 `readBytes` 会整文件载入内存）；
- CSV 读写（配合 `PageResult` / 导出场景）；
- 压缩与解包（zip 上传/下载）。

### 测试支持（待补）

来自外部评审指出的方向。可考虑：

- 测试夹具：几组常用的合法/非法证件号、日期边界、分页参数；
- MockMvc 助手：把"请求 → 统一响应信封"的断言收敛成一个方法；
- 日志断言工具：在集成测试里断言"日志中不出现原始密码/令牌"。

### 可观测性与性能

- **`ApiLogAspect` 日志级别可调**：成功路径固定 INFO，且默认 `logArgs`/`logResult` 均为 true，
  高 QPS 下每个请求要付两次全量 Jackson 序列化 + 脱敏树遍历。建议支持按接口降到 DEBUG，
  或提供全局采样。
- **MDC 跨线程池透传**：`TraceIdFilter` 只覆盖 servlet 线程，`@Async` / `CompletableFuture` 里 traceId 会丢。
  可提供 `TaskDecorator`。
- **`LogSanitizer` 双重序列化**：先 `valueToTree` 再 `writeValueAsString`，等于序列化两次；
  `MAX_NODES` 只限制遍历节点数，不限制最终字符串大小。

### Redis 封装

- `hGet` / `hGetAll` 的返回类型应从 `Object` / `Map<Object,Object>` 收窄为 `String` / `Map<String,String>`，
  与 `StringRedisTemplate` 的契约一致；
- `getObject` / `getList` 遇到脏数据直接抛异常，可加"读取失败时删除并返回 null"的显式选项，
  避免单条坏 key 造成持续 500。

### 安全

- `CorsConfig` 只拦字面 `"*"`；`allowed-origin-patterns: ["https://*.example.com"]` 配合
  `allow-credentials=true` 仍能通过校验，语义上等于"任意子域可携带凭证"；
- `JwtService` 不支持 `kid` 与密钥轮换，轮换会导致滚动发布期间 401 抖动；
- 统一的**参数签名**方案（`HashUtils` 已有 HMAC 原语，缺"排序 → 拼串 → 签名 → 校验"的完整流程）。

### 示例与文档

- `examples/demo-app` 目前只演示了日志、异常与分页，三个最有卖点的能力（`RedisUtils`、
  `@RequestLock`、`JwtService`）没有可 curl 的端点，测试里也只断言了 Bean 存在；
- `docs/` 与 README 已双语，后续新增内容需同步两份。

### 依赖治理

- `framework-spring-boot-starter` 把 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis`
  都作为**强制**传递依赖。非 Web / 无 Redis 的应用会被一并拖入。改为 `optional` 需要评估对现有使用方的影响。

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

## 版本升级提示

升级到 Spring Boot 4 的额外工作量已评估：只有 `LogSanitizer` 与 `RedisUtils` 需要适配 Jackson 3
（包名 `com.fasterxml.jackson.*` → `tools.jackson.*`，异常改为 unchecked）；其余代码只用 `jakarta.*`，
3 与 4 共用同一命名空间。详见 [ARCHITECTURE.zh-CN.md](ARCHITECTURE.zh-CN.md) 的已知边界。
