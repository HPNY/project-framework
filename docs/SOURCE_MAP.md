# 来源清单与抽取取舍

## 1. 盘点范围

| 工作区 | 路径 | 技术栈 | 通用基础设施概况 |
| --- | --- | --- | --- |
| peritoneal | `D:\workspaces\peritoneal` | Spring Boot 2.7 / Java 8 | 数值、日期、身份证、Redis、JWT、分页、异常、统一响应、CORS、Swagger、SM3 |
| Hemodialysis | `D:\workspaces\Hemodialysis` | Spring Boot 2.7 / Java 8 | 上述全部 + 接口日志切面、Excel、请求锁、审计 diff、SM3/AES/MD5、XML/RestTemplate |
| hemodialysis-schedule | `D:\workspaces\hemodialysis-schedule` | Spring Boot 2.7 / Java 8 | 数值、日期、Redis、简化业务 |
| his-soap | `D:\workspaces\his-soap` | Spring Boot 2.7 / Java 8 | 数值、日期、Redis、JWT、接口日志、分页/异常/统一响应、CORS、Swagger、Access 导出 |

四个项目均使用 Maven、Spring Boot 2.7.16（peritoneal 的父子版本混用 2.7.16/2.7.6）、Java 8、UTF-8 与分层包结构 `api / service / repository / entity / model / utils`。大量类去掉包名后完全相同。

## 2. 纳入框架的映射

| 源资产（项目） | 框架位置 | 处理方式与调整 |
| --- | --- | --- |
| `BigDecimalUtils`（4 个项目） | `framework-core/.../BigDecimalUtils` | 保留 `add/sub/mul/div/round`、百分比、解析；删除 URR、spKt/V、透析充分性等医疗公式；修复除零与 scale 处理，补充 `BigDecimal` 重载 |
| `DateTimeUtils`（4 个项目） | `framework-core/.../DateTimeUtils` | 保留日期解析格式化、周/月/季/半年边界、年龄、天数；改为严格解析并显式抛异常；去除透析龄；修复原实现用 `LocalTime` 读取年月日的问题 |
| `IdCardUtil`（peritoneal、Hemodialysis） | `framework-core/.../IdCardUtils` | 保留 15/18 位校验、出生日期、性别、年龄、转换、脱敏；统一 trim/大写；严格日期；删除随机生成和 `main` |
| `EncryptionUtils` 的 SM3（peritoneal、Hemodialysis） | `framework-core/.../HashUtils.sm3Hex` | 改为 UTF-8；补充 SHA-256、SHA-512、HMAC-SHA256、常量时间比较；不把无密钥摘要称作“签名” |
| `SymmetricEncryptionUtils`（Hemodialysis） | `framework-core/.../AesGcmUtils` | 不保留旧 CBC 实现；改为 AES-GCM + 随机 IV + 认证标签；密钥由调用方提供，无默认密钥 |
| `JwtUtils`（peritoneal、Hemodialysis、his-soap） | `framework-spring-boot-starter/.../security/JwtService` | 配置注入密钥；限制 HS256；校验 `iss/aud/exp/iat/jti`；异常统一 401；不包含旧刷新逻辑 |
| `RedisUtils`（4 个项目） | `framework-spring-boot-starter/.../redis/RedisUtils` | 精简为高频命令 + Jackson JSON 对象读写；移除 `keys(pattern)` 与非原子自增过期等危险/冗余接口；不依赖 fastjson2 |
| `PageUtils`、`PageInfo`（peritoneal、Hemodialysis） | `framework-spring-boot-starter/.../web/PageQuery`、`PageResult`、`PageUtils` | 统一 1 起始页码；单页上限 200；排序白名单；支持 Spring Data `Pageable` 与手写 SQL 的 `of(list,total,query)` |
| `ResponseWrapper`、`RespCode`、`BusinessException`、`CustomizeExceptionHandler`（peritoneal、Hemodialysis、his-soap） | `framework-spring-boot-starter/.../web/ApiResponse`、`ErrorCode/CommonErrorCode`、`BusinessException`、`GlobalExceptionHandler` | 保留 `code/message/result` 结构；改为 `ErrorCode` 接口便于业务扩展；按错误类型返回真实 HTTP 状态；去除 `printStackTrace` 与堆栈泄漏 |
| `LogInfo`、`LogInfoRecordAspect`（Hemodialysis、his-soap） | `framework-spring-boot-starter/.../logging` 的 `@ApiLog`、`ApiLogAspect`、`LogSanitizer`、`FrameworkLogProperties` | 由“固定业务包全拦截”改为显式注解；移除 `LogInfo.accessToken` 与请求头记录；参数/结果脱敏截断；业务失败 WARN、未知异常 ERROR；不保留 ThreadLocal 数据载体 |
| 日志 TraceId（源项目未统一实现） | `framework-spring-boot-starter/.../logging/TraceIdFilter` | 新增安全请求 ID 生成/透传、MDC 与响应头；请求后恢复 MDC |
| `CorsConfig`（peritoneal、Hemodialysis、his-soap） | `framework-spring-boot-starter/.../web/CorsConfig` + `FrameworkWebProperties` | 默认关闭；来源可配置；拒绝“凭证 + 通配符来源”的不安全组合 |
| `logback-spring.xml`（4 个项目） | `examples/demo-app/src/main/resources/logback-spring.xml` | 保留控制台 + 滚动文件；增加 traceId、压缩历史与独立 ERROR 文件；移除未被使用的 logstash 注释配置；作为推荐模板而非强制 Starter 资源 |
| `RequestLock`、`RequestKeyParam`、`RedisRequestLockAspect`、`RequestKeyGenerator`（Hemodialysis） | `framework-spring-boot-starter/.../lock` | 去掉业务包硬编码；改用框架异常与 429；保留 SET NX + Lua 释放；键生成增加循环引用/JDK 类型防护；默认 TTL 5 秒 |

> 另有两个类**不是**从源项目抽取的，因此不在上表：`MaskingUtils` 是把 `IdCardUtils` 内部重复的“保留首尾、隐藏中间”动作抽成通用基元，供各类证件工具复用；`PassportUtils` 是按 P2 预留的护照号格式校验（四个源项目均无此需求，确认不需要可整类删除）。

## 3. 有意不纳入的代码及原因

| 源资产 | 不纳入原因 / 后续建议 |
| --- | --- |
| `AccessUtils`、`PeritonealUtils`、`ExportPeriodUtils`、`ColumnLabelUtils`、质控校验与指标枚举 | 与 Access 表结构、质控业务、报表模板强耦合，属于医疗领域逻辑；留在业务或拆独立质控模块 |
| `ExamReportMatcher`、`LabReportAggregationUtils`、HIS 检验/检查请求模型、`HISResponseWrapper` | HIS 对接/医疗业务模型，不是跨领域基础设施；可另建 `his-integration-model` |
| `TokenValidAspect`、`UserContextHolder`、`UserContextHolderConfig` | 依赖业务用户/角色/机构仓储与旧 JWT 语义；通用鉴权需重新设计为过滤器/Spring Security 与会话存储，不搬运 |
| `LyraTokenUtil` | 特定 OAuth2 平台集成；原实现 trust-all TLS、缓存键仅 URL、过期计算 bug、响应泄漏；不建议复用，后续应重写为独立集成模块 |
| `ExcelUtils`、`@ExcelExport`、`@ExcelImport`、`ExcelClassField` | 仅 Hemodialysis 中存在且没有任何调用者；审查发现 null 值导出异常、空表头 ClassCastException、数值格式/Locale、缺列跳过校验、上传无限制、资源不释放等阻断问题；后续建议基于 POI 5.x 或 EasyExcel 重写为独立可选模块，本版不迁入 |
| `MD5Utils` | 无业务调用者；MD5 已不适合安全用途；框架提供 SHA-256/HMAC-SM3 等替代 |
| `RestTemplateUtils`、`XMLUtils` | 旧 RestTemplateUtils 每次 new 无超时，XMLUtils 无调用；价值有限。后续可补统一的 `RestTemplate`/HTTP 客户端与 XXE 安全配置，本版未纳入 |
| `AuditDiffUtils`、`@AuditFieldDesc`、`FieldChangeView` | 可作为后续审计模块；当前只比较当前类字段、不处理继承/集合并依赖业务模型，先在业务侧保留 |
| `EmptyStringAsNullLocalDateDeserializer`、`@DateFormatYMD`/`@DateFormatYMDhms` | 可选的 Jackson/校验定制；需统一全局策略后引入，本版未纳入 |
| `SwaggerConfig`（Springfox 3） | 基础信息、包名、服务器地址绑定项目，且 Springfox 3 与 Boot 2.7 需额外兼容配置；建议各项目按需使用 Springdoc/OpenAPI |
| `CasignProperties`、`DynamicDataSourcePicker`、医信签/联众 bsoft 工具、`HISRequestWrapper` 等 | 特定厂商、特定数据源或 HIS 协议，非通用框架资产 |

## 4. 未直接复制的安全修正

1. 所有旧 JWT/AES 密钥不进入新框架；不提供默认 JWT 密钥。
2. 不保留日志中的 `accessToken` 字段与 original `requestRawJson`/`responseRawJson` 原样输出。
3. 不保留 `printStackTrace`、返回固定 HTTP 200 的异常处理方式。
4. 不保留 `SymmetricEncryptionUtils` 的固定 IV/CBC 实现。
5. 不把 `UserContextHolder` 静态可写依赖原样带入框架。
6. 不把身份证随机生成（非安全随机数、虚假区划）作为生产 API。

详细安全迁移清单见 [SECURITY.md](SECURITY.md)。

## 5. 结构规范建议

后续业务项目建议统一：

```text
com.example.<service>
├── api              # Controller / 接口入口，不堆业务逻辑
├── service + impl   # 业务编排
├── repository       # 数据访问
├── entity           # 持久化对象
├── model
│   ├── param        # 入参（配合 Validation）
│   ├── result       # 出参
│   └── enums        # 业务枚举（可实现 ErrorCode）
├── config           # 业务配置（区分通用配置）
└── support          # 业务专属 helper，不把领域逻辑放进框架 utils
```

- `framework-core` 的包只放与业务无关的纯工具；
- 日志用 `@ApiLog`，不要在每个 Controller 手写重复的入出参日志；
- 新增通用能力先评估是否跨两个以上项目复用，再提交到框架并附测试。
