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
| 日志泄漏令牌 | 访问日志由 `@ApiLog` 显式触发，不读取/记录请求头与令牌；密码、令牌、密钥、证件、手机号、银行卡等字段自动替换为 `***` |
| 二进制/文件日志膨胀或泄密 | 嵌套 `byte[]` 只记录长度；`MultipartFile` 只记录文件名与大小；流与 Servlet 对象不展开 |
| 堆栈泄漏 | 全局异常处理写结构化日志；客户端只收到通用错误信息与稳定错误码 |
| CORS 默认任意来源 | 默认关闭；启用必须显式配置来源；携带凭证时禁止通配符来源 |
| TraceId 日志注入 | 只接受 8–64 位字符白名单的请求 ID，否则重新生成；请求结束后恢复 MDC |
| 身份证/护照脱敏失效 | `mask` 只接受合法证件号，非法输入抛异常；`MaskingUtils` 保证非空入参绝不原样返回 |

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

- 日志脱敏是“按字段名 + 内容形态”的安全网，不是数据分类分级系统。业务应避免把完整证件号、个人隐私、密钥等放入被 `@ApiLog` 标注接口的普通字段；新增敏感字段时请加入 `extra-sensitive-keys` 或使用 `@ApiLog(args=false)`。
- `@RequestLock` 只能避免短时间重复提交，**不提供跨请求幂等性保证**；关键业务仍需数据库唯一约束或幂等表。
- 证件真实性不能靠本地校验保证：`IdCardUtils` / `PassportUtils` 只做格式与结构校验，真实身份核验必须调用第三方实名核验接口。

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
| `framework.jwt.clock-skew` | `30s` | 多节点时钟偏差容忍，上限 300 秒 |
