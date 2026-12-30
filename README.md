# project-framework

从四个既有工作区（`peritoneal`、`Hemodialysis`、`hemodialysis-schedule`、`his-soap`）的重复代码中，整理出的通用 Java / Spring Boot 2 项目框架。

- 技术基线：**Java 8 + Spring Boot 2.7.16 + Maven**，与四个源项目保持一致，便于迁移。
- 代码定位：`com.hpny`，框架版本 `1.0.0`。
- 核心原则：只保留与医疗业务无关的能力；修复硬编码密钥、敏感日志、`printStackTrace`、分页语义矛盾等不能直接复用的实现。

## 1. 目录结构

```text
project-framework
├── framework-core                     # 纯 Java 工具，不依赖 Spring
│   └── .../core/util
│       ├── BigDecimalUtils            # 精确小数运算、百分比
│       ├── DateTimeUtils              # Java 8 时间解析/格式化/周期边界
│       ├── IdCardUtils                # 身份证 + 港澳台居民居住证：校验、解析、转换、脱敏
│       ├── PassportUtils              # 护照号格式校验与脱敏（P2 预留，非核验）
│       ├── MaskingUtils               # 通用"保留首尾、隐藏中间"脱敏基元
│       ├── HashUtils                  # SHA-256/512、HMAC-SHA256、SM3、常量时间比较
│       └── AesGcmUtils                # AES-GCM 认证加密（随机 IV）
├── framework-spring-boot-starter      # 自动装配的 Spring Boot Starter
│   └── .../framework
│       ├── autoconfigure              # 自动装配入口
│       ├── web                        # 统一响应、分页、异常处理、CORS
│       ├── logging                    # @ApiLog、脱敏、TraceId、访问日志切面
│       ├── security                   # JwtService 与配置
│       ├── redis                      # RedisUtils
│       └── lock                       # @RequestLock / @RequestKeyParam / Lua 释放
├── examples/demo-app                  # 可运行示例，也是脚手架模板
├── scripts/new-project.ps1            # 生成独立新项目
├── docs
│   ├── ARCHITECTURE.md                # 架构、请求流程、扩展点与限制
│   ├── SOURCE_MAP.md                  # 四个工作区的来源与取舍清单
│   └── SECURITY.md                    # 安全修复、迁移注意事项
└── pom.xml
```

## 2. 快速开始

环境要求：JDK 8、Maven 3.6+（已在 Maven 3.9.4 验证）。示例默认不要求本机启动 Redis；只有实际调用 Redis 能力时才需要可用实例。

```powershell
cd project-framework

# 运行全部测试并安装到本地 Maven 仓库
mvn clean install

# 启动示例（也可以直接 java -jar examples/demo-app/target/framework-example-1.0.0.jar）
cd examples/demo-app
mvn spring-boot:run
```

验证接口：

```powershell
# 1) 问候 + 请求追踪
Invoke-RestMethod "http://localhost:8080/api/demo/hello?name=demo"

# 2) 接口日志脱敏（响应不会回显密码、令牌）
$body = @{
  username = "alice"
  password = "SuperSecret123!"
  token    = "Bearer abc.def.ghi"
  remark   = "visible-note"
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/echo" `
  -ContentType "application/json" -Body $body

# 3) 统一业务异常、参数校验、分页与 404
Invoke-RestMethod "http://localhost:8080/api/demo/business-error"
Invoke-RestMethod "http://localhost:8080/api/demo/page?pageNumber=1&pageSize=2"
```

预期响应示例：

```json
{
  "code": "10000",
  "message": "操作成功",
  "result": {
    "message": "Hello, demo!",
    "traceId": "客户端未传时自动生成",
    "serverTime": "2026-12-30 15:30:00"
  }
}
```

控制台和日志文件会输出带 `traceId` 的日志，接口访问记录形如 `api_call outcome=success target=DemoController.echo ...`。日志示例文件位于 `examples/demo-app/logs/`，默认同时写入滚动 INFO 文件与单独 ERROR 文件。

## 3. 快速创建新项目

先在本机安装框架（只需一次）：

```powershell
cd project-framework
mvn install
```

再生成一个独立的新项目：

```powershell
.\scripts\new-project.ps1 `
  -ArtifactId order-service `
  -PackageName com.example.orders `
  -GroupId com.example `
  -TargetDirectory ..\order-service

cd ..\order-service
mvn test
mvn spring-boot:run
```

脚本会：

1. 以 `examples/demo-app` 为模板生成独立 POM（只依赖 `framework-spring-boot-starter`）。
2. 重写包路径、启动类名、应用名；例如 `DemoApplication` 会变为 `OrderServiceApplication`。
3. 复制示例接口、测试和推荐的 `logback-spring.xml`。
4. 生成后可直接运行测试；把示例接口与测试删除即可得到干净业务工程。

> 团队协作或换机器时，将 `framework-spring-boot-starter` 与 `framework-core` 发布到内部 Maven 仓库，并把 `<framework.version>` 指向发布版本即可。

## 4. 已整理的能力

### 4.1 framework-core（纯 Java）

| 工具类 | 主要能力 | 相对源实现的关键调整 |
| --- | --- | --- |
| `BigDecimalUtils` | `add/sub/mul/div/round` 的 `double` 与 `BigDecimal` 重载、百分比、解析 | 去除透析充分性等业务公式；统一 `BigDecimal.valueOf`；除零与负数精度显式报错 |
| `DateTimeUtils` | 日期时间解析格式化、日/周/月/季/半年边界、周岁、天数与完整周数 | 严格解析（`2024-02-30` 不再被自动纠正）；不静默吞异常；去除透析龄等业务方法 |
| `IdCardUtils` | 居民身份证与港澳台居民居住证的 15/18 位校验、出生日期、性别、年龄、15→18 转换、脱敏 | 严格日期校验；统一 trim/大写；补 `83` 台湾居民居住证码段（与身份证同结构同算法，无需新分支）；`mask` 只接受合法号码、非法输入抛异常；移除不安全随机生成与带 `main` 的演示代码 |
| `MaskingUtils` | 通用"保留首尾、隐藏中间"脱敏（`maskHeadTail`） | 新增，无源项目：从 `IdCardUtils.mask` 抽出的通用基元，供各类证件工具复用；保证非空入参绝不原样返回，首尾覆盖全长时整体打码 |
| `PassportUtils` | 护照号格式校验与脱敏（`isValid`/`normalize`/`mask`） | 新增，无源项目（P2 预留）：护照号无校验位、无内嵌生日与性别，**只能做格式与字符集判断，不能核验真伪**；确认无需求可整类删除 |
| `HashUtils` | SHA-256、SHA-512、HMAC-SHA256、SM3、常量时间比较 | 固定 UTF-8；移除 MD5；SM3 仅作为摘要原语，不当作带密钥签名 |
| `AesGcmUtils` | AES-128/192/256-GCM、Base64 封装、随机密钥生成 | 替换固定 IV 的 AES-CBC；每次随机 12 字节 IV，带认证标签，密钥完全由调用方管理 |

证件工具的范围边界：**只覆盖"结构化证件"**——即带校验位、且内嵌出生日期与性别位的证件（居民身份证、港澳台居民居住证）。护照、通行证等不透明字符串不在 `IdCardUtils` 范围内，否则调用方会误以为拿到了一个"已校验"的结果。真实性最终必须由第三方实名核验接口保证。

### 4.2 framework-spring-boot-starter

| 包 | 组件 | 说明 |
| --- | --- | --- |
| `web` | `ApiResponse<T>` | `code / message / result` 统一响应 |
| `web` | `ErrorCode`、`CommonErrorCode`、`BusinessException` | 业务错误码契约与异常；业务可自定义枚举实现 `ErrorCode` |
| `web` | `GlobalExceptionHandler` | 统一处理业务异常、Bean Validation、类型/参数错误、404/405/415、未知异常；不向客户端泄漏堆栈 |
| `web` | `PageQuery`、`PageResult<T>`、`PageUtils` | 1 起始页码；单页 1–200；支持排序字段白名单；与 Spring Data `Page/Pageable` 互转 |
| `logging` | `@ApiLog`、`ApiLogAspect` | 显式标记需要访问日志的类/方法；记录目标、HTTP 方法、URI、耗时、脱敏参数、脱敏结果 |
| `logging` | `LogSanitizer` | 按字段名脱敏密码、令牌、密钥、身份证、手机号、银行卡等；截断超长内容；文件/流只记录类型或长度 |
| `logging` | `TraceIdFilter` | 生成/透传安全的 `X-Request-Id`，写入 MDC 与响应头，请求结束恢复 MDC |
| `security` | `JwtService`、`JwtProperties`、`JwtTokenException` | 配置注入的 HS256 JWT 签发/校验；强制校验签发者、受众、算法、过期与必备声明 |
| `redis` | `RedisUtils` | 精简后的 Redis 常用操作封装与 Jackson JSON 对象读写 |
| `lock` | `@RequestLock`、`@RequestKeyParam`、`RequestLockAspect` | Redis SET NX 原子加锁 + Lua 比对锁值释放；参数/嵌套字段生成 key |

## 5. 核心用法

### 5.1 统一响应与业务异常

```java
@GetMapping("/orders/{id}")
public ApiResponse<OrderView> get(@PathVariable Long id) {
    OrderView order = orderService.find(id);
    if (order == null) {
        throw new BusinessException(CommonErrorCode.NOT_FOUND, "订单不存在");
    }
    return ApiResponse.success(order);
}
```

默认错误码与 HTTP 状态：

| 错误码 | 含义 | HTTP |
| --- | --- | --- |
| `10000` | 成功 | 200 |
| `10400` | 请求参数错误 | 400 |
| `10401` | 未认证或凭证无效 | 401 |
| `10403` | 无权访问 | 403 |
| `10404` | 资源不存在 | 404 |
| `10405` | 请求方法不支持 | 405 |
| `10409` | 请求冲突 | 409 |
| `10415` | 不支持的媒体类型 | 415 |
| `10429` | 操作过于频繁 | 429 |
| `10500` | 系统内部异常 | 500 |

业务自定义错误码示例：

```java
public enum OrderErrorCode implements ErrorCode {
    ORDER_LOCKED("20001", "订单已锁定，不能修改", 409);
    // 构造器、getCode/getMessage/getHttpStatus 略
}
```

### 5.2 日志：显式标记 + 自动脱敏

```java
@PostMapping("/orders")
@ApiLog
public ApiResponse<OrderView> create(@Valid @RequestBody CreateOrderRequest request) {
    return ApiResponse.success(orderService.create(request));
}
```

- `@ApiLog` 可加在方法或整个 Controller 类上；`@ApiLog(args = false, result = false)` 可减少敏感或超大内容的记录。
- 默认脱敏字段包括密码类、`token` / `accessToken` / `refreshToken`、`authorization`、`secret`、`idCard`、`mobile` / `phone`、`bankCard`、`cvv` / `pin` 等，并支持 `extra-sensitive-keys` 追加。
- `byte[]` 只记录为 `byte[n]`，`MultipartFile` 只记录文件名与大小，Servlet 请求/响应、`BindingResult` 和输入输出流不展开。
- 日志模板不记录原始请求头、令牌、查询字符串或文件内容。`@ApiLog` 成功记 INFO，业务失败记 WARN，非预期异常记 ERROR 并带堆栈（仅服务端）。
- 推荐直接复用 `examples/demo-app/src/main/resources/logback-spring.xml`：控制台 + INFO 滚动文件 + 独立 ERROR 文件，每行带 `[traceId=...]`。Starter 自身不放置 `logback-spring.xml`，避免强制覆盖业务项目的日志配置。

### 5.3 JWT（默认关闭）

```java
@Autowired
private JwtService jwtService;

String token = jwtService.createToken("alice", Collections.singletonMap("tenant", "org-1"));
Claims claims = jwtService.parse(token);      // 失败抛 JwtTokenException(HTTP 401)
String subject = jwtService.getSubject(token);
boolean ok = jwtService.validateToken(token, "alice");
```

启用方式（推荐环境变量，不写入仓库）：

```powershell
$key = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key)
$env:FRAMEWORK_JWT_SECRET = [Convert]::ToBase64String($key)
$env:FRAMEWORK_JWT_ENABLED = "true"
```

```yaml
framework:
  jwt:
    enabled: true
    secret: ${FRAMEWORK_JWT_SECRET}
    issuer: project-framework
    audience: web
    expiration: 12h
    clock-skew: 30s
```

- 密钥必须是 **Base64 编码的至少 32 字节随机值**；缺失、格式错误或过短时启动失败。
- 固定使用 HS256 验签，并校验 `iss`、`aud`、`exp`、`sub`、`jti`、`iat`；附加声明不能覆盖这些保留字段。
- 本服务是**无状态**的：不包含登录接口、刷新令牌、主动吊销与权限控制。需要退出即失效时，请在业务侧用 Redis 维护 `jti` 黑名单，并在统一过滤器/Spring Security 中接入。

### 5.4 Redis 与防重提交

```java
@Autowired
private RedisUtils redisUtils;

redisUtils.set("order:1:status", "PAID", 30, TimeUnit.MINUTES);
OrderSnapshot snapshot = redisUtils.getObject("order:1:snapshot", OrderSnapshot.class);
```

```java
@PostMapping("/orders/{orderId}/submit")
@RequestLock(prefix = "order-submit", expire = 10)
public ApiResponse<Void> submit(@RequestKeyParam("orderId") Long orderId) {
    // 同一 orderId 的并发提交只允许一个进入；重复请求返回 429 / 10429
    return ApiResponse.success();
}
```

- 锁为 Redis `SET key value NX EX`；`finally` 中通过 Lua 脚本仅删除自己持有的锁值，避免误删他人锁。
- 锁不自动续期：`expire` 应大于正常执行时间；方法执行超过 TTL 后可能被并发进入。
- 使用 `RedisUtils` / `@RequestLock` 时应用需具备可用的 Redis 与 `spring.redis.*` 配置；仅引入 Starter 或启动示例不需要连接 Redis。

### 5.5 分页

```java
@GetMapping("/orders")
public ApiResponse<PageResult<OrderView>> list(@Valid PageQuery query) {
    Pageable pageable = PageUtils.toPageable(query, allowedSortFields); // 白名单校验
    Page<Order> page = orderRepository.findAll(pageable);
    return ApiResponse.success(PageUtils.toPageResult(page));
}
```

- 页码从 **1** 开始，默认 `pageSize=10`，最大 200。
- 排序字段必须传白名单；未传白名单时只接受字母/数字/下划线/点号组成的字段名。

## 6. 配置项

```yaml
framework:
  web:
    cors:
      enabled: false                         # 默认关闭
      allowed-origin-patterns: []            # 启用时必填，例如 https://admin.example.com
      allowed-methods: [GET, POST, PUT, PATCH, DELETE, OPTIONS]
      allowed-headers: ["*"]
      allow-credentials: false
      max-age: 3600
  logging:
    trace-id:
      enabled: true
      header-name: X-Request-Id
      mdc-key: traceId
    api:
      enabled: true
      log-args: true
      log-result: true
      max-payload-length: 2048
      extra-sensitive-keys: []
  jwt:
    enabled: false                           # 默认关闭
    # secret: ${FRAMEWORK_JWT_SECRET}       # 启用时必填：Base64、解码后至少 32 字节
    issuer: project-framework
    audience: web
    expiration: 12h
    clock-skew: 30s                          # 0–300 秒
```

补充说明：

- CORS 默认不注册；启用时必须提供明确的 `allowed-origin-patterns`。当 `allow-credentials=true` 时，禁止使用 `*`，否则启动报错。
- `framework.logging.api.enabled=false` 时不注册访问日志切面；`framework.logging.trace-id.enabled=false` 时不注册追踪过滤器。
- 参数、结果长度超过 `max-payload-length` 时截断并追加截断标记。
- 自定义 `Code`/`Message` 契约或响应字段时，可提供自己的 `GlobalExceptionHandler` 并禁用框架 Bean；框架所有 Bean 都带 `@ConditionalOnMissingBean`。
- 更多扩展点、请求链路和限制见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 7. 与旧项目的差异与迁移

框架不是旧工具类的机械拷贝，类名与行为有有意调整：

| 旧实现 | 新实现 | 注意事项 |
| --- | --- | --- |
| 四个项目 `BigDecimalUtils` 混入透析公式 | `BigDecimalUtils` 只保留数值运算 | 医疗公式放回业务模块 |
| `DateTimeUtils` 失败返回 `null`、SMART 日期解析 | 严格解析、抛 `DateTimeParseException` | 边界调用需捕获或先校验 |
| `ResponseWrapper` + 返回 HTTP 200 的全局异常 | `ApiResponse` + 按错误类型返回 4xx/5xx | 若前端依赖“业务错误仍为 200”，需要适配 |
| `PageInfo` 注释从 0 开始、代码从 1 开始 | `PageQuery` 明确从 1 开始 | 迁移分页参数时不要重复增减 1 |
| `LogInfoRecordAspect` 扫描固定业务包并记录令牌 | `@ApiLog` 显式标记 + 脱敏 | 为需要记录的接口补注解 |
| 硬编码 JWT/AES 密钥 | 全部配置注入，默认无密钥 | 旧密钥已暴露，必须轮换，不能沿用 |
| Springfox Swagger 绑定具体业务包 | 未纳入框架 | 需要时按项目单独引入 Springdoc/OpenAPI |

完整来源清单、未纳入项及原因见 [docs/SOURCE_MAP.md](docs/SOURCE_MAP.md)；上线前必读安全事项见 [docs/SECURITY.md](docs/SECURITY.md)。

## 8. 测试

```powershell
mvn test
```

- `framework-core`：37 个测试（数值精度、严格日期、身份证与港澳台居住证校验、脱敏基元与边界、护照格式、标准摘要向量、AES-GCM 篡改检测等）。
- `framework-spring-boot-starter`：40 个测试（分页、统一异常、脱敏键覆盖、TraceId、JWT、Redis、CORS、防重提交锁与锁 key 生成等）。
- `examples/demo-app`：7 个集成测试（真实 Spring Boot 上下文、自动装配、MockMvc 接口、脱敏日志捕获、JWT 开启场景）。
- 另用脚手架脚本生成 `order-service` 示例项目并执行其 7 个测试，均已通过。

## 9. 许可证

[MIT](LICENSE)。版权所有 (c) 2026 HPNY。
