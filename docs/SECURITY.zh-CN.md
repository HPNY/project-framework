# 安全说明

[English](SECURITY.md) | [简体中文](SECURITY.zh-CN.md)

本文记录本框架内置的安全措施、安全默认值，以及**使用方必须自行承担**的安全责任。

> 本文所述措施来自静态设计与代码审查，未进行动态渗透测试。业务系统上线前应由相关负责人完成风险确认与修复。

## 1. 框架内置的安全措施

| 风险 | 框架处理 |
| --- | --- |
| 硬编码密钥 | 框架源码**不包含任何密钥**；JWT 默认关闭，启用必须从环境变量或密钥管理系统提供 Base64 随机密钥，过短或缺失时启动失败 |
| JWT 校验不足 | 固定 HS256 算法白名单、强制校验 `iss` / `aud`、必备检查 `exp` / `iat` / `jti` / `sub`；时钟偏差上限 300 秒；失败统一 401 |
| 不安全的对称加密 | `AesGcmUtils` 使用 AES-GCM、每次随机 12 字节 IV、128 位认证标签校验；密钥完全由调用方注入 |
| MD5 与快速摘要 | 不提供 MD5；提供 SHA-256 / SHA-512 / HMAC-SHA256 / SM3 摘要原语与常量时间比较 |
| 口令存储 | **不提供**口令哈希能力，也不建议用快速摘要存口令；口令必须使用 Argon2id / scrypt / PBKDF2 / BCrypt 等加盐慢哈希 |
| 日志泄漏令牌 | 访问日志由 `@ApiLog` 显式触发，不读取/记录请求头；参数按形参名记录并按字段名脱敏；所有字符串值、表单/query 值、JSON 文本节点与异常摘要还会按高置信度内容模式掩盖紧凑 JWT、Bearer 令牌、PEM 私钥与敏感 `key=value` 片段。这是安全网，不保证覆盖任意自定义令牌格式或编码后的密文——必要时使用 `@ApiLog(args=false)` |
| 调试明文绕过脱敏 | `framework.logging.api.debug-raw-keys` **仅**在 `dev`/`local` profile 下生效；其它 profile 一律忽略并告警，生效时也会打印启动告警。即便生效也只对名称精确匹配的 String/CharSequence/Character 字段输出明文——容器、数组、二进制、上传文件与摘要仍脱敏。禁止在生产启用；明文值会完全绕过内容脱敏 |
| 二进制/文件日志膨胀或泄密 | 嵌套 `byte[]` 只记录长度；`MultipartFile` 只记录文件名与大小；流与 Servlet 对象不展开 |
| 堆栈泄漏 | 全局异常处理写结构化日志；客户端只收到通用错误信息与稳定错误码 |
| CORS 默认任意来源 | 默认关闭；启用必须显式配置来源；携带凭证时禁止通配符来源 |
| TraceId 日志注入 | 只接受 8–64 位字符白名单的请求 ID，否则重新生成；请求结束后恢复 MDC |
| 身份证/护照脱敏失效 | `mask` 只接受合法证件号，非法输入抛异常且不回显原文；`MaskingUtils` 隐藏区间全部打码，首尾覆盖全长时整体打码，不泄漏被隐藏位置上的非星号原文 |

## 2. 使用框架时必须自行承担的事项

### 2.1 密钥与配置

- `framework.jwt.enabled` 默认 `false` 仅是“未启用”，**不等于接口已受保护**。一旦对外提供业务接口，必须接入认证/授权过滤器。
- 密钥从环境变量、密钥管理系统或配置中心读取，不要写入 `application.yml` 明文提交到仓库。
- 不要关闭 TLS 证书校验。
- 框架升级或密钥疑似泄露时，必须轮换密钥；轮换方案见 [ARCHITECTURE.zh-CN.md](ARCHITECTURE.zh-CN.md) 的 JWT 设计说明。

### 2.2 认证与授权

- `JwtService` 只做令牌签发与校验，**不包含**登录、刷新令牌、吊销列表与权限控制。需要“退出即失效”时，用 Redis 维护 `jti` 黑名单，并在统一过滤器或 Spring Security 中接入鉴权。
- 不要把组织标识/租户号塞进 `iss`；组织与租户应作为独立业务声明并在业务侧校验。
- 为所有公开接口设置上传大小、超时与限流。

### 2.3 业务侧责任

- 日志脱敏是“按参数/字段名 + 高置信度内容形态”的安全网，不是数据分类分级系统。编码后的值、自定义令牌格式、未知字段名以及普通字段中的完整证件号仍可能漏过；新增敏感字段请加入 `extra-sensitive-keys`，避免记录原始业务载荷，或使用 `@ApiLog(args=false)`。
- `@RequestLock` 只能避免短时间重复提交，**不提供跨请求幂等性保证**；关键业务仍需数据库唯一约束或幂等表。
- 证件真实性不能靠本地校验保证：`IdCardUtils` / `PassportUtils` 只做格式与结构校验，真实身份核验必须调用第三方实名核验接口。
- 排障能力按“不需要原文 token”设计：JWT 校验失败会记录失败原因、清洗后的 `kid` 与 12 位十六进制 `SHA-256` 指纹，足以把客户端 token 与服务端事件关联。不要为了取得原文 token 在生产或共享环境开启 `debug-raw-keys`。

## 3. 安全默认值速查

| 配置 | 默认值 | 安全含义 |
| --- | --- | --- |
| `framework.jwt.enabled` | `false` | 不自动注册 `JwtService`；启用需要自备强密钥 |
| `framework.web.cors.enabled` | `false` | 不开放跨域 |
| `framework.logging.trace-id.enabled` | `true` | 自动生成/透传请求 ID，并清理 MDC |
| `framework.logging.api.enabled` | `true` | 仅对 `@ApiLog` 生效，不拦截未标记接口 |
| `framework.logging.api.log-args` | `true` | 记录参数（已脱敏）；敏感接口应显式关闭 |
| `framework.logging.api.log-result` | `true` | 记录返回值（已脱敏）；敏感接口应显式关闭 |
| `framework.logging.api.max-payload-length` | `2048` | 限制日志单条载荷长度 |
| `framework.logging.api.debug-raw-keys` | `[]` | 本地调试白名单，仅 `dev`/`local` 生效；对精确匹配的 String 字段输出明文，其它环境忽略 |
| Actuator 端点 | 仅 `health` + `info` | `show-details=never`；不暴露 `env`/`beans`/`configprops`/`mappings`，连接串、环境变量与 Bean 关系保持内部 |
| `framework.jwt.clock-skew` | `30s` | 多节点时钟偏差容忍，上限 300 秒 |
