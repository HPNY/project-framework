# project-framework

一个用于业务服务的 Java 通用框架：纯 Java 工具集 + Spring Boot 自动装配（统一响应与异常、脱敏访问日志、JWT、Redis 工具与分布式锁）。

[English](README.md) | [简体中文](README.zh-CN.md)

## 1. 目录结构

```text
project-framework
├── framework-core                     # 纯 Java 工具，不依赖 Spring
│   ├── .../core/util
│       ├── BigDecimalUtils            # 精确小数运算、百分比
│       ├── DateTimeUtils              # 日期时间解析/格式化/周期边界
│       ├── IdCardUtils                # 身份证 + 港澳台居民居住证：校验、解析、转换、脱敏
│       ├── PassportUtils              # 护照号格式校验与脱敏（P2 预留，非核验）
│       ├── MaskingUtils               # 通用"保留首尾、隐藏中间"脱敏基元
│       ├── BeanMapUtils               # Bean ↔ Map 互转（含明确的类型转换规则）
│       ├── FileUtils                  # 字节/文本文件读写 + Base64 编解码
│       ├── RandomStringUtils          # 基于 SecureRandom 的安全随机串
│       ├── IOUtils                    # 流拷贝、限长读取、静默关闭
│       ├── ResourceUtils              # classpath 资源读取
│       ├── SystemUtils                # PID、JVM/OS 信息、堆、运行时长、本机 IP
│       ├── HttpUtils                  # 基于 JDK HttpClient 的薄封装（超时、安全重试）
│       ├── HttpResult                 # 响应记录（状态码、响应体、响应头）
│       ├── HttpTransportException     # 传输层失败——不是 HTTP 状态码
│       ├── HashUtils                  # SHA-256/512、HMAC-SHA256、SM3、常量时间比较
│       ├── AesGcmUtils                # AES-GCM 认证加密（随机 IV）
│       ├── BooleanUtils               # 宽容解析 1/Y/true/yes/on/t
│       ├── CharUtils                  # Unicode 感知空白判定与清理
│       ├── CsvUtils                   # RFC 4180 风格 CSV 读写与流式读取
│       ├── ZipUtils                   # 目录压缩/解包，含限额与 Zip Slip 防护
│       ├── RequestSignUtils           # 请求签名规范串与验签
│       ├── AnnotatedFieldUtils        # 按注解扫描字段路径与值
│       └── BeanDiffUtils              # 深度属性差异与路径
│   └── .../core/cache
│       └── CacheService               # 业务对象缓存契约（纯 Java）
├── framework-spring-boot-starter      # 自动装配的 Spring Boot Starter
│   └── .../framework
│       ├── autoconfigure              # 自动装配入口
│       ├── web                        # 统一响应、分页、异常处理、CORS
│       ├── logging                    # @ApiLog、脱敏、TraceId、访问日志切面
│       ├── http                       # framework.http.* 配置 + HttpClient Bean
│       ├── json                       # JsonUtils（统一复用注入的 ObjectMapper）
│       ├── validation                 # @InArray、@IdCardValid + ValidationUtils
│       ├── jackson                    # @Masked 响应字段脱敏
│       ├── security                   # JwtService 与配置
│       ├── cache                      # CacheService 实现（RedisCacheService）
│       ├── redis                      # RedisUtils
│       └── lock                       # @RequestLock / @RequestKeyParam / Lua 释放
├── framework-test                     # 测试支持（test scope）：@FrameworkRedisTest + JwtTestFactory
├── application                        # 你的业务应用骨架（可运行、面向生产形态）
├── modules/                           # 可选的仓库内业务模块（见 scripts/new-module.ps1）
├── examples/demo-app                  # 可运行示例，也是脚手架模板
├── scripts/new-project.ps1            # 生成独立新项目
├── scripts/new-module.ps1             # 生成仓库内业务模块
├── docs
│   ├── ARCHITECTURE.md                # 架构、请求流程、扩展点与限制
│   ├── DEVELOPMENT.md                 # 扩展指南：模块、分层、配置与发布
│   ├── SECURITY.md                    # 安全措施、默认值与业务侧责任
│   └── ROADMAP.md                     # 尚未完成的 P1/P2 改进项
└── pom.xml
```

## 2. 快速开始

> **复制式基座**：本仓库是长期维护的基座；开始一个业务项目时，复制整个仓库后在副本里开发。保留项、删除项与改名建议见 [docs/DEVELOPMENT.zh-CN.md](docs/DEVELOPMENT.zh-CN.md#9-把本仓库复制为项目基座)。

环境要求：**JDK 17+**。**无需安装 Maven**——仓库自带 Maven Wrapper（锁定 Maven 3.9.9），下面所有命令用 `.\mvnw.cmd` 即可（Linux/macOS 用 `./mvnw`）。每次推送都由 GitHub Actions 在 JDK 17/21 矩阵上验证。示例默认不要求本机启动 Redis；只有实际调用 Redis 能力时才需要可用实例。

```powershell
cd project-framework

# 运行全部测试并安装到本地 Maven 仓库
.\mvnw.cmd clean install

# 启动示例（在仓库根目录执行，Maven Wrapper 在这里）
.\mvnw.cmd -pl examples/demo-app spring-boot:run

# 也可以直接运行打包后的 jar
java -jar examples/demo-app/target/framework-example-3.0.0.jar
```

`install` 只需一次：可运行模块依赖同仓库的 `framework-*` 制品，干净克隆必须先发布到本地仓库，否则 `spring-boot:run` 解析不到依赖。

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

# 3) 统一业务异常、参数校验与分页
Invoke-RestMethod "http://localhost:8080/api/demo/business-error"
Invoke-RestMethod "http://localhost:8080/api/demo/page?pageNumber=1&pageSize=2"

# 不存在的路径返回统一错误体与 404，而不是堆栈
Invoke-RestMethod "http://localhost:8080/api/demo/not-found" -ErrorAction SilentlyContinue

# 4) RedisUtils 与 @RequestLock（需本机 Redis 可用）
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/redis?key=greeting&value=hello"
Invoke-RestMethod "http://localhost:8080/api/demo/redis?key=greeting"
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/lock?orderId=order-1"

# 5) JwtService（仅当 framework.jwt.enabled=true 且配置了合法 secret 时端点才存在）
$token = (Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/jwt/token?subject=alice").result.token
Invoke-RestMethod "http://localhost:8080/api/demo/jwt/verify?token=$token"
```

预期响应结构：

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

控制台和日志文件会输出带 `traceId` 的日志，接口访问记录形如 `api_call outcome=success target=DemoController.echo ...`。默认同时写入滚动 INFO 文件与单独 ERROR 文件。

## 3. 作为项目基座扩展

本仓库既是框架，也是你后续业务项目的落点。提供三种扩展方式，选定一种并保持统一。

### 3.1 直接在 application/ 内写业务代码

`application/`（`project-application`）是可运行、面向生产形态的 Spring Boot 应用骨架：已按 `web` / `service` / `repository` / `model` / `mapper` 分层，配置了多环境 profile、统一响应与访问日志。启动后把示例业务替换成你的业务即可：

```powershell
cd project-framework
.\mvnw.cmd install -DskipTests        # 只需一次：把框架模块发布到本地仓库
.\mvnw.cmd -pl application spring-boot:run

# 健康/版本探针与示例分页接口
Invoke-RestMethod "http://localhost:8080/api/v1/system/info"
Invoke-RestMethod "http://localhost:8080/actuator/health"
# 可选接口文档：.\mvnw.cmd -pl application -Popenapi spring-boot:run（不要加 -am）
Invoke-RestMethod "http://localhost:8080/v3/api-docs"
Invoke-RestMethod "http://localhost:8080/api/v1/examples?pageNumber=1&pageSize=10"
```

`spring-boot:run` 千万不要加 `-am`：它是直接目标调用，会在 reactor 的每个项目上执行，而框架库模块没有启动类，必然失败。

配置分层：`application.yml` 放公共默认值，`application-dev.yml` 与 `application-prod.yml` 覆盖环境差异（生产用 `SPRING_PROFILES_ACTIVE=prod`）。密钥一律从环境变量读取，禁止提交明文。

### 3.2 新增 Maven 业务模块

用仓库内脚手架在 `modules/` 下新增模块（自动注册到根 POM）：

```powershell
.\scripts\new-module.ps1 `
  -ArtifactId order-service `
  -PackageName com.example.orders `
  -Description "订单域"

.\mvnw.cmd -pl modules/order-service -am test
```

生成的模块继承根 POM（Java 17、编译 `-parameters`、MapStruct/Lombok 注解处理器、依赖管理），并依赖 `framework-spring-boot-starter`。在 `application/pom.xml` 中加入 `com.hpny:order-service` 依赖，即可由应用骨架对外提供该模块接口。

### 3.3 生成独立项目

当新项目必须独立仓库维护时，改用模板生成独立工程（见 3.4 节）。

### 3.4 独立项目脚手架

先在本机安装框架（只需一次）：

```powershell
cd project-framework
.\mvnw.cmd install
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

生成的工程不带 Maven Wrapper，需要本机安装 Maven 3.9+。（仓库内的模块与 `application/` 使用仓库自带的 `./mvnw`。）

脚本会：

1. 以 `examples/demo-app` 为模板生成独立 POM（依赖 `framework-spring-boot-starter`，测试依赖 `framework-test`，并预置 MapStruct 1.6.3 与 Lombok）。由于 starter 的 Web / Validation / AOP / Redis 依赖已改为 `optional`，模板显式声明 `spring-boot-starter-web`、`-validation`、`-aop`、`-data-redis` 四个 starter。
2. 重写包路径、启动类名、应用名；例如 `DemoApplication` 会变为 `OrderServiceApplication`。
3. 复制示例接口、测试和推荐的 `logback-spring.xml`。
4. 生成后可直接构建与运行测试；把示例接口与测试删除即可得到干净业务工程。

生成的项目已预置 **MapStruct 1.6.3 + Lombok**：`@Mapper(componentModel = "spring")` 与 `@Data` / `@Getter` / `@Setter` 无需额外配置即可编译。`examples/demo-app` 中的 `EchoView`（Lombok 生成访问器）与 `EchoMapper`（MapStruct）就是现成示例，`EchoMapperIntegrationTest` 验证生成的 Mapper Bean 可注入且不会把 `password` / `token` 映射进响应。注解处理器统一配置在**根 POM**（`maven-compiler-plugin` 的 `pluginManagement`）中，顺序为 **lombok → lombok-mapstruct-binding → mapstruct-processor → spring-boot-configuration-processor**（不能调换，否则 MapStruct 看不到 Lombok 生成的访问器；最后一项生成 `@ConfigurationProperties` 元数据）。配置了 `annotationProcessorPaths` 后 javac 只运行其中列出的处理器，后续新增处理器必须一并加入——**优先加到根 POM**，因为模块若重复声明会**替换**父级列表而不是追加。生成的独立项目保留这份顺序的副本。不需要 MapStruct 或 Lombok 时，删除 POM 中对应依赖与示例 Mapper；基座内还需同步精简根 POM 的处理器列表。

> 团队协作或换机器时，将 `framework-spring-boot-starter` 与 `framework-core` 发布到内部 Maven 仓库，并把 `<framework.version>` 指向发布版本即可。

完整的分层约定、自动装配扩展点、配置层级与检查清单见 [docs/DEVELOPMENT.zh-CN.md](docs/DEVELOPMENT.zh-CN.md)（[English](docs/DEVELOPMENT.md)）。

## 4. 已整理的能力

### 4.1 framework-core（纯 Java）

| 工具类 | 主要能力 | 要点与约定 |
| --- | --- | --- |
| `BigDecimalUtils` | `add/sub/mul/div/round` 的 `double` 与 `BigDecimal` 重载、百分比、解析；`format`（千分位/科学计数法开关）、`formatPercent`、带分组的 `percentText` | 统一用 `BigDecimal.valueOf` 转换 double，避免二进制浮点误差；除零与负数精度显式报错；格式化固定 `Locale.ROOT` 的 `.` / `,`，HALF_UP，科学计数法按有效数字取整 |
| `BooleanUtils` | 宽容布尔解析：`true/1/y/yes/on/t` 与 `false/0/n/no/off/f`，忽略大小写与 Unicode 空白 | `parse` 对空白返回 null、未知文本抛 `IllegalArgumentException`；`parseBoolean(value, defaultValue)` 对空白/未知返回默认值 |
| `DateTimeUtils` | 日期时间解析格式化、日/周/月/季/半年边界、周岁、天数与完整周数 | 严格解析，非法日期（如 `2024-02-30`）抛 `DateTimeParseException` 而不是静默纠正；空白输入返回 `null`；`age` 返回 `int` 并在 null / 倒序时抛异常，`daysInclusive` 倒序时抛异常（而不是静默返回 `0`），`format` 即使日期为 null 也会先校验 pattern |
| `IdCardUtils` | 居民身份证与港澳台居民居住证的 15/18 位校验、出生日期、性别、年龄、15→18 转换、脱敏 | 严格日期校验；空白处理感知 Unicode（全角空格 U+3000 与不换行空格 U+00A0 一并去除）并统一大写；支持 81/82/83 港澳台居住证码段（与身份证同结构同算法，无需新分支）；`mask` 只接受合法号码、非法输入抛异常 |
| `MaskingUtils` | 通用"保留首尾、隐藏中间"脱敏（`maskHeadTail`） | 从 `IdCardUtils.mask` 抽出的通用基元，供各类证件工具复用；隐藏区间全部打码，首尾覆盖全长时整体打码，绝不让被隐藏位置上的非星号原文出现在返回值中 |
| `BeanMapUtils` | Bean ↔ `Map<String,Object>` 互转 | 基于 JDK 自带 `Introspector`，遵守 JavaBeans 语义（只处理可读属性，不碰静态/transient/计算属性）；`beanToMap(bean, true)` 可保留 null；`mapToBean` 支持数字与 `String` 互转，**类型不兼容时抛异常而不是静默丢数据** |
| `AnnotatedFieldUtils` | 按字段注解收集「路径 → 值」，支持嵌套 Bean、集合、Map、数组与继承字段 | 路径形如 `customer.email` / `items[0].price` / `map[key]`；按对象身份去重防循环引用（共享引用只展开一次），null 字段保留，深度上限 32，JDK 类型不反射展开 |
| `BeanDiffUtils` | 深度属性比较，返回 `Difference(path, before, after)` 列表 | 路径以 `$` 开头；支持 Bean / List / Set / Map / 数组；不同 Map/List/Set 实现按结构语义比较（数组仍要求类型一致）；类型不匹配与 null/非 null 作为差异返回而不是抛异常；循环引用按对象对去重；集合报告 `.size`、数组报告 `.length` |
| `FileUtils` | 字节/文本文件读写、Base64 编解码、可读大小、流式 `copy(Path/OutputStream/InputStream)` 与 `forEachLine` | 基于 `Files` 与 `java.util.Base64`，**不用** `sun.misc.BASE64Encoder`；写入时自动创建父目录；大文件走流式路径，不把整个文件载入内存 |
| `CsvUtils` | UTF-8 CSV 读写（`write` / `read`，支持流式逐行读取） | 记录分隔符 CRLF；含逗号、双引号、CR/LF 的字段加引号，内部双引号写成 `""`；支持多行字段、LF/CR、UTF-8 BOM；引号未闭合抛 `IOException`；空行与单字段空串可区分 |
| `ZipUtils` | 目录 zip 压缩与解包（`zipDirectory` / `unzip`、`ZipLimits`） | 流式复制不整包载入内存；解包默认限额 10,000 条目 / 单条 100 MiB / 总量 1 GiB（可用 `unzip(zip, target, limits)` 覆盖），先写临时文件再替换，拒绝 Zip Slip、非法路径与已有符号链接；`zipDirectory` 跳过符号链接与目标 zip 自身 |
| `RandomStringUtils` | 安全随机串：`alphanumeric` / `numeric` / `letters` | 用 `SecureRandom` 而非 `java.util.Random`（后者可预测，用于验证码或令牌等同于没有随机性）；javadoc 明确说明不要用它生成密钥 |
| `IOUtils` | 流拷贝（可带字节上限）、`readBytes`（可设上限）、`readText`、`closeQuietly` | 工具**从不关闭**传入的流——归属始终是调用方；限长读取是防 OOM 护栏，超限立即失败并在消息里带上上限值 |
| `ResourceUtils` | 读 classpath 资源：`readBytes` / `readText` / `exists` / `toUri` / `openStream` | 查找顺序为上下文 ClassLoader → 自身 ClassLoader → 系统 ClassLoader，普通应用、Spring Boot fat jar 与嵌套加载器下都能找到；容忍前导斜杠 |
| `SystemUtils` | `pid`、`javaVersion`、`jvmName`、`osName`、`osArch`、`availableProcessors`、堆指标、`uptimeMillis`、`startedAt`、`localIp` | `localIp` 在 `getLocalHost` 失败时回退到遍历网卡（容器里很常见），两者都拿不到时返回 `Optional.empty()` 而不是抛异常 |
| `HttpUtils` | 基于 JDK `HttpClient` 的薄封装：`get` / `postJson` / `postForm` / `send` / `getWithRetry` / `sendWithRetry`，以及 `newClient()` 与共享的 `defaultClient()` | 推荐默认值：**连接超时 3 秒、请求超时 10 秒、不跟随重定向、不自动重试**。`sendWithRetry` 只接受幂等方法（GET/HEAD/OPTIONS），且只在传输层失败或 408/429/502/503/504 时重试——重试 POST 可能重复扣款，500 通常是确定性缺陷。非 2xx 是 `HttpResult` 而**不是异常**；只有传输层失败才抛 `HttpTransportException`。不做熔断——请用 resilience4j / Sentinel |
| `HttpResult` / `HttpTransportException` | 响应记录（`statusCode`、`body`、`headers`、`isSuccess()`、`header()`）与传输层异常 | `body` 仅文本（二进制响应请直接用 `HttpClient`）；`body` 为 null 时归一为 `""` |
| `PassportUtils` | 护照号格式校验与脱敏（`isValid`/`normalize`/`mask`） | P2 预留：护照号无校验位、无内嵌生日与性别，**只能做格式与字符集判断，不能核验真伪**；确认无需求可整类删除 |
| `HashUtils` | SHA-256、SHA-512、HMAC-SHA256、SM3、常量时间比较，均同时提供 `String` 与 `byte[]` 重载 | 固定 UTF-8；不提供 MD5；`byte[]` 重载可对二进制直接摘要，无需绕经字符串（绕经会在非法 UTF-8 上被静默替换成 U+FFFD）；null 入参统一抛 `NullPointerException`；SM3 仅作为摘要原语，不当作带密钥签名。BouncyCastle 已由 `application` 与独立项目模板声明，复制出的项目开箱可用 SM3；仅直接使用 `framework-core` 时才需自行引入 |
| `RequestSignUtils` | 请求签名流程：`canonicalString` / `sign` / `verify` | 规范串 = 大写方法、路径、按参数名自然序排序并 URL 编码的 `k=v&...`、timestamp、nonce，以 \n 分隔；HMAC-SHA256 小写十六进制；验签常量时间比较；方法/路径/时间戳/nonce/参数名不允许换行 |
| `AesGcmUtils` | AES-128/192/256-GCM、Base64 封装、随机密钥生成 | 每次加密使用随机 12 字节 IV 并带 128 位认证标签；密钥完全由调用方管理，框架不提供任何默认密钥 |

证件工具的范围边界：**只覆盖"结构化证件"**——即带校验位、且内嵌出生日期与性别位的证件（居民身份证、港澳台居民居住证）。护照、通行证等不透明字符串不在 `IdCardUtils` 范围内，否则调用方会误以为拿到了一个"已校验"的结果。真实性最终必须由第三方实名核验接口保证。

### 4.2 framework-spring-boot-starter

| 包 | 组件 | 说明 |
| --- | --- | --- |
| `web` | `ApiResponse<T>` | `code / message / result` 统一响应 |
| `web` | `ErrorCode`、`CommonErrorCode`、`BusinessException` | 业务错误码契约与异常；`ErrorCode.fromCode(enumType, code)` 返回 `Optional`（未知/ null 为空），`requireFromCode` 未知时抛 `IllegalArgumentException` |
| `web` | `GlobalExceptionHandler`、`ValidationExceptionHandler` | 统一处理业务异常、Bean Validation、类型/参数错误、内容协商 406、上传超限 413、异步超时 503、404/405/415、未知异常；不向客户端泄漏堆栈；`ConstraintViolationException` 由独立的 `ValidationExceptionHandler` 处理（缺少 validation 依赖时不加载） |
| `web` | `PageQuery`、`PageResult<T>`、`PageUtils` | 1 起始页码；单页 1–200；支持排序字段白名单；与 Spring Data `Page/Pageable` 互转 |
| `logging` | `@ApiLog`、`ApiLogAspect` | 显式标记需要访问日志的类/方法；记录目标、HTTP 方法、URI、耗时、带参数名的脱敏参数、脱敏结果；`@ApiLog(level = ApiLog.Level.DEBUG)` 可按接口配置成功路径级别（TRACE/DEBUG/INFO/WARN），级别未开启时跳过脱敏序列化；日志失败不影响业务结果或原始异常 |
| `logging` | `LogSanitizer` | 按敏感参数/字段名脱敏（含 `user[password]` 等嵌套写法）；所有字符串叶子与错误摘要再经高置信度内容模式（`sanitizeText`）掩盖：紧凑 JWT、Bearer 令牌、PEM 私钥及 `password=`/`token:` 键值文本；单次序列化流式脱敏（`SanitizingJsonGenerator`），最终字符串按 `max-payload-length` 截断；`sanitizeJson` / `sanitizeForm` / `sanitizeQuery` 供 HTTP 日志复用；文件/流只记录类型或长度 |
| `logging` | `TraceIdFilter` | 生成/透传安全的 `X-Request-Id`，写入 MDC 与响应头，请求结束恢复 MDC |
| `logging` | `MdcTaskDecorator` | 跨线程池透传 MDC（`traceId` 等）并恢复工作线程原有上下文；自动注册为 Bean，Spring Boot 自动应用到默认任务执行器，`@Async` 日志保留 traceId |
| `security` | `JwtService`、`JwtProperties`、`JwtTokenException` | 配置注入的 HS256 JWT 签发/校验；强制校验签发者、受众、算法、过期与必备声明；令牌头携带 `kid`（`framework.jwt.kid`，默认 `primary`），`previous-keys` 支持平滑密钥轮换（旧密钥只验签不签发，兼容无 `kid` 的历史令牌） |
| `cache` | `CacheService`、`RedisCacheService` | 业务对象缓存契约（JSON 对象）：`get` / `put` / `evict` / `getOrLoad`；`getOrLoad` 在进程内保证并发只加载一次；自动装配为可选，`RedisUtils` 继续保留给底层命令 |
| `redis` | `RedisUtils` | 精简后的 Redis 常用操作封装与 Jackson JSON 对象读写；`hGet` 返回 `String`、`hGetAll` 返回 `Map<String,String>`；`getObject` / `getList` 的 `deleteOnFailure` 重载在反序列化失败时删除坏 key 并返回 null（默认行为仍抛异常） |
| `lock` | `@RequestLock`、`@RequestKeyParam`、`RequestLockAspect` | Redis SET NX 原子加锁 + Lua 比对锁值释放；key 采用 v2 长度前缀规范编码（Map/Set/字段顺序无关）并计算 SHA-256，原始参数值不进入 Redis key；`delimiter` 仅为源码兼容保留 |
| `validation` | `@InArray` | 限定取值必须落在给定集合；`ignoreCase` 与 `allowBlank` 可配，`allowBlank=false` 时 null 与空白都会被拒绝 |
| `validation` | `@IdCardValid` | 声明式证件号校验，委托给 `IdCardUtils`，规则不会两处漂移 |
| `validation` | `ValidationUtils` | 编程式校验，**支持分组**；`validate` 抛出的 `BusinessException` 消息与 `GlobalExceptionHandler` 保持同一格式（`字段: 提示; ...`），`violations` 返回原始集合供自行处理 |
| `json` | `JsonUtils` | JSON 统一入口；注入容器里**唯一**的 `ObjectMapper`，因此与 `RedisUtils` 完全一致，不会退化成另一套日期/空值/未知字段策略 |
| `http` | `FrameworkHttpProperties`、`HttpClient` Bean、`SanitizedHttpClient` | 由 `framework.http.*` 配置的共享连接池客户端。配置里只放**客户端层面**的项（`connect-timeout`、`follow-redirects`）——请求超时与重试次数留在调用处，因为"配了却不生效"比不配更糟。开启 `framework.http.logging.enabled=true` 时，`HttpClient` Bean 会被 `SanitizedHttpClient` 装饰，记录脱敏后的出站请求/响应日志 |
| `jackson` | `@Masked` + `MaskType` | 在 **API 响应**中脱敏字段（`ALL` / `MOBILE` / `ID_CARD`）；不修改原对象的值，同一实体仍可用于持久化 |

> **依赖治理（3.1.0）**：`spring-boot-starter-web`、`spring-boot-starter-validation`、`spring-boot-starter-aop`、`spring-boot-starter-data-redis` 在 starter 中已改为 `optional`，不再强制传递给使用方。使用 Web 统一响应/全局异常/CORS/TraceId/日志脱敏、`@InArray`/`@IdCardValid`/`ValidationUtils`、`@ApiLog`/`@RequestLock`、`RedisUtils`/`CacheService` 的项目需按需显式声明对应 starter（`examples/demo-app` 与脚手架模板已全部声明）。非 Web 应用只需 starter 即可启动，自动装配按 classpath 条件安静降级。详见 [docs/ARCHITECTURE.zh-CN.md](docs/ARCHITECTURE.zh-CN.md) 第 12 节。

### 4.3 framework-test

独立的测试支持模块，使用方以 **test scope** 引入。JUnit、Spring Boot Test 与 Testcontainers 随它传递到测试类路径，不影响生产依赖。

| 组件 | 说明 |
| --- | --- |
| `@FrameworkRedisTest` | 一个注解启动真实 Redis：基于 Testcontainers（默认镜像 `redis:7-alpine`）与 Spring Boot `@ServiceConnection(name = "redis")`，`RedisUtils` / `CacheService` / `@RequestLock` 自动连向容器；无 Docker 时默认跳过，设置 `-Dframework.test.redis.require-docker=true` 后缺失 Docker 会直接失败（CI 使用） |
| `JwtTestFactory` | 每次生成新的 32 字节随机密钥，提供可直接使用的 `JwtProperties` / `JwtService`，避免在测试里硬编码密钥 |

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
| `10000` | 操作成功 | 200 |
| `10400` | 请求参数错误 | 400 |
| `10401` | 未认证或凭证无效 | 401 |
| `10403` | 无权访问 | 403 |
| `10404` | 资源不存在 | 404 |
| `10405` | 请求方法不支持 | 405 |
| `10406` | 请求的响应格式不支持 | 406 |
| `10409` | 请求冲突 | 409 |
| `10413` | 请求内容过大 | 413 |
| `10415` | 不支持的媒体类型 | 415 |
| `10429` | 操作过于频繁，请稍后重试 | 429 |
| `10500` | 系统异常，请联系管理员 | 500 |
| `10503` | 服务暂时不可用，请稍后重试 | 503 |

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
- 默认脱敏字段包括密码类、`token` / `accessToken` / `refreshToken`、`authorization`、`secret`、`secretKey` / `accessKey` / `apiKey`、`idCard`、`mobile` / `phone`、`bankCard`、`cvv` / `pin`、一次性验证码（`smsCode`、`verifyCode`、`otp`、`captcha`）等，并支持 `extra-sensitive-keys` 追加。
- `byte[]` 只记录为 `byte[n]`，`MultipartFile` 只记录文件名与大小，Servlet 请求/响应、`BindingResult` 和输入输出流不展开。
- 日志模板不记录原始请求头、令牌、查询字符串或文件内容。`@ApiLog` 成功记 INFO，业务失败记 WARN，非预期异常记 ERROR 并带堆栈（仅服务端）。
- JWT 校验失败且 DEBUG 开启时输出 `jwt_validation_failed reason=... kid=... fingerprint=...`，不包含 token 与声明值；`reason` 取值为 `expired`、`malformed`、`bad-signature`、`unsupported`、`missing-claim`、`invalid`、`missing-token`，`fingerprint` 为 `SHA-256(token)` 的前 12 位小写十六进制。`@ApiLog` 的异常摘要还会追加直接 cause 的简单类名，不输出 cause message。
- 受控本地排障：配置 `framework.logging.api.debug-raw-keys: [token]` 并激活 `dev` 或 `local` profile。仅名称精确匹配且值为 String/CharSequence/Character 的参数/结果字段（如 `token`）输出明文，其余字段继续脱敏；其它 profile 下该配置会被忽略并记录告警，生效时启动日志也会告警。禁止在生产环境启用。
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
- 不记录 token 的校验排障：将 `com.hpny.framework.security.JwtService` 调到 DEBUG，查看安全诊断事件 `jwt_validation_failed`（失败原因、清洗后的 `kid`、token 指纹）。需要本地解析 token 时，使用 `-Dspring.profiles.active=dev`/`local` 并配置 `framework.logging.api.debug-raw-keys: [token]`；此时调试日志会包含原始 token，仅限本机使用。

### 5.4 缓存、Redis 与防重提交

```java
@Autowired
private CacheService cache;

// 写入 JSON 对象，5 分钟后过期（ttl 传 null 表示不过期，但业务数据应尽量设置 TTL）
cache.put("order:1:snapshot", snapshot, Duration.ofMinutes(5));

// 读取；未命中返回 null
OrderSnapshot cached = cache.get("order:1:snapshot", OrderSnapshot.class);

// 未命中时加载并写回；同一 key 的并发未命中在本进程内只调用一次 loader
OrderSnapshot loaded = cache.getOrLoad("order:1:snapshot", OrderSnapshot.class,
        Duration.ofMinutes(5), () -> orderRepository.load(orderId));

cache.evict("order:1:snapshot");
```

```java
// 底层命令仍走 RedisUtils：Hash / List / Set / ZSet、自增，或 getTemplate() 原生命令
@Autowired
private RedisUtils redisUtils;

redisUtils.set("order:1:status", "PAID", 30, TimeUnit.MINUTES);
OrderSnapshot snapshot = redisUtils.getObject("order:1:snapshot", OrderSnapshot.class);
```

- 业务对象缓存优先依赖 `CacheService`：它是纯 Java 接口（`framework-core`），实现是 starter 里的
  `RedisCacheService`。`RedisUtils` 继续公开、不废弃，作为底层命令入口。
- 缓存值以 JSON 存储，复用 `RedisUtils` 和容器里同一个 `ObjectMapper`；未命中返回 `null`。
  `getOrLoad` 的“只加载一次”只在**单个 JVM 内**成立，多实例部署时仍可能各自加载一次；
  框架不提供 Caffeine / 二级缓存，有热点 key 需求时可自定义 `CacheService` Bean 覆盖默认实现。
- 缓存值无法反序列化时，`get` 抛 `IllegalStateException`；`getOrLoad` 会删除该 key 并按未命中重新加载。

```java
@PostMapping("/orders/{orderId}/submit")
@RequestLock(prefix = "order-submit", expire = 10)
public ApiResponse<Void> submit(@RequestKeyParam("orderId") Long orderId) {
    // 同一 orderId 的并发提交只允许一个进入；重复请求返回 429 / 10429
    return ApiResponse.success();
}
```

- 锁为 Redis `SET key value NX EX`；`finally` 中通过 Lua 脚本仅删除自己持有的锁值，避免误删他人锁。
- 锁**不自动续期也不可重入**：`expire` 应大于正常执行时间，否则 TTL 到期后可能被并发进入；嵌套调用同一把锁会自锁直到 TTL 过期。
- 使用 `RedisUtils` / `@RequestLock` 时应用需具备可用的 Redis 与 `spring.data.redis.*` 配置；仅引入 Starter 或启动示例不需要连接 Redis。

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
- 排序字段应始终传白名单。未传白名单时，字段名**首字符必须为字母**，其后可为字母、数字、下划线或点号。

### 5.6 测试支持（framework-test）

```xml
<dependency>
    <groupId>com.hpny</groupId>
    <artifactId>framework-test</artifactId>
    <version>${framework.version}</version>
    <scope>test</scope>
</dependency>
```

```java
@FrameworkRedisTest
class OrderRedisTest {

    @Autowired
    private CacheService cacheService;

    @Test
    void cacheWorksAgainstRealRedis() {
        cacheService.put("order:1", snapshot, Duration.ofMinutes(5));
        // ...
    }
}

class JwtServiceTest {

    @Test
    void issuesAndValidatesToken() {
        JwtService jwtService = JwtTestFactory.create();
        String token = jwtService.createToken("alice");
        assertTrue(jwtService.validateToken(token, "alice"));
    }
}
```

- `@FrameworkRedisTest` 默认使用 `redis:7-alpine` 镜像，可用系统属性 `-Dframework.test.redis.image=redis:7.4-alpine` 覆盖。需要本机或 CI 有可用的 Docker；检测不到 Docker 时，标注该注解的测试会自动跳过，不会失败。CI 可设置 `-Dframework.test.redis.require-docker=true`，使 Docker 缺失时直接失败而不是静默跳过；仓库自带的工作流会在 `docker info` 预检后启用该参数。
- 它已包含 `@SpringBootTest`（默认 `MOCK` 环境）；需要 `RANDOM_PORT` 时，在测试类上再直接标 `@SpringBootTest(webEnvironment = ...)`。
- `JwtTestFactory` 每次生成新的随机密钥；需要把密钥注入 Spring 上下文时，先取一次 `randomSecret()` 保存到变量，再交给 `@DynamicPropertySource`。
- Testcontainers 是 `framework-test` 的普通依赖（不是 `optional`），使用方无需额外添加；本模块只在 test scope 使用，不会进入生产包。

### 5.7 出站 HTTP 请求/响应脱敏日志

```yaml
framework:
  http:
    logging:
      enabled: true
```

```java
@Autowired
private HttpClient httpClient;

// 必须使用注入的 httpClient；不传 client 的重载内部使用 HttpUtils.defaultClient()，不经过脱敏日志
HttpResult result = HttpUtils.postJson(httpClient, "https://api.example.com/orders",
        "{\"orderId\":1,\"password\":\"secret\"}");
```

日志形如：

```text
http_call outcome=success method=POST uri=https://api.example.com/orders?token=*** elapsedMs=128 status=200 reqBody={"orderId":1,"password":"***"} respBody={"accessToken":"***"}
```

- 仅在 `framework.http.logging.enabled=true` 时启用（默认关闭）；开启后自动装配的 `HttpClient` Bean 是 `SanitizedHttpClient` 装饰器，业务代码无需改动，同步与 `sendAsync` 均生效。
- **只覆盖通过注入的 `HttpClient` Bean 发起的调用**。`HttpUtils.get(url)` / `postJson(url, body)` / `postForm(url, form)` 这些不传 client 的重载内部使用 `HttpUtils.defaultClient()`，不会经过脱敏日志；需要日志时请改用 `HttpUtils.get(httpClient, url)` 等带 client 参数的重载。RestTemplate、WebClient、OkHttp 等其它客户端不在覆盖范围内。
- 只记录脱敏后的结构化类型：`application/json`（含 `+json`）与 `application/x-www-form-urlencoded`；`text/plain`、XML、multipart、二进制只记录 `[content-type=..., body not logged]`。
- 请求体/响应体超过 `max-body-length` 时整体放弃记录，只写 `[body too large: >N bytes]`——绝不先截断再脱敏；损坏的 JSON 只写 `[unparseable json, length=N]`。
- URI 的 query 按参数名脱敏（`token=***` 等）；请求/响应头默认不记录，`log-headers=true` 时 `Authorization`、`Cookie`、`Set-Cookie`、`*token*` 等敏感头整体替换为 `***`。
- 传输层异常不吞、不改异常类型，只额外记一条 `http_call outcome=error` 摘要，不包含请求体/响应体；日志构建失败不会影响调用结果。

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
      # 仅本地排障：只在 dev/local profile 下生效
      # debug-raw-keys: [token]
  jwt:
    enabled: false                           # 默认关闭
    # secret: ${FRAMEWORK_JWT_SECRET}       # 启用时必填：Base64、解码后至少 32 字节
    kid: primary                             # 当前签发密钥标识，写入 JWT 头 kid
    previous-keys: []                        # 轮换期间旧密钥：[{kid: old, secret: ...}]，仅验签
    issuer: project-framework
    audience: web
    expiration: 12h
    clock-skew: 30s                          # 0–300 秒
  http:
    connect-timeout: 3s                      # 建立连接超时
    follow-redirects: false                  # 不跟随重定向
    logging:
      enabled: false                         # 默认关闭：出站 HTTP 调用脱敏日志
      log-headers: false                     # 默认不记录请求/响应头
      log-request-body: true                 # 仅记录 JSON / x-www-form-urlencoded
      log-response-body: true
      max-body-length: 2048                  # 超过即整体不记录 body
```

补充说明：

- CORS 默认不注册；启用时必须提供明确的 `allowed-origin-patterns`。当 `allow-credentials=true` 时，禁止任何包含 `*` 的来源模式（`*`、`https://*.example.com` 等），否则启动报错。
- `framework.logging.api.enabled=false` 时不注册访问日志切面；`framework.logging.trace-id.enabled=false` 时不注册追踪过滤器。
- 参数、结果长度超过 `max-payload-length` 时截断并追加截断标记。
- `framework.logging.api.debug-raw-keys` 是本地调试白名单，仅当 active/default profiles 包含 `dev` 或 `local` 时生效，否则忽略并告警；只对名称精确匹配的 String/CharSequence/Character 值生效，容器与特殊对象仍脱敏。
- `framework.http.logging.enabled=true` 时 `HttpClient` Bean 是 `SanitizedHttpClient` 装饰器；业务自定义的 `HttpClient` Bean 仍优先生效（可用 `SanitizedHttpClient` 自行包装）。
- 自定义 `Code`/`Message` 契约或响应字段时，可提供自己的 Bean，框架 Bean 均带 `@ConditionalOnMissingBean` 并让位。**唯一例外是 `traceIdFilter`**：请设置 `framework.logging.trace-id.enabled=false` 后自行注册，以便自行控制过滤器顺序。
- 更多扩展点、请求链路和限制见 [docs/ARCHITECTURE.zh-CN.md](docs/ARCHITECTURE.zh-CN.md)（英文版：[ARCHITECTURE.md](docs/ARCHITECTURE.md)）。

上线前必读安全事项见 [docs/SECURITY.zh-CN.md](docs/SECURITY.zh-CN.md)（英文版：[SECURITY.md](docs/SECURITY.md)）。

尚未完成的改进项与优先级见 [docs/ROADMAP.zh-CN.md](docs/ROADMAP.zh-CN.md)。

## 7. 测试

```powershell
.\mvnw.cmd test
```

- `framework-core`：194 个测试（数值精度、精确整数转换、Unicode 空白、身份证/护照校验、脱敏、摘要与 AES-GCM、Bean↔Map、字段注解扫描与跨容器实现的结构化深度比较、循环引用、文件流式 IO、CSV round-trip、zip 限额与 Zip Slip/符号链接、请求签名、安全随机串、classpath 资源、系统信息、HTTP 调用与重试等）。
- `framework-spring-boot-starter`：278 个测试（分页与溢出处理、统一异常含方法参数校验/请求绑定/`ResponseStatusException`、自动装配条件与降级客户端、带参数名的日志脱敏、内容模式脱敏、嵌套敏感参数名与失败兜底、`debug-raw-keys` profile 策略与明文规则、JWT 校验失败诊断（原因/kid/指纹）与日志捕获、`@ApiLog` 日志失败隔离、MDC 跨线程、JWT kid/轮换/必要声明与构造期校验、缓存抽象、Redis 返回类型与失败即删除、CORS 校验、出站 HTTP 脱敏日志/取消/委托、规范化哈希请求锁 key、JSON 生成器脱敏不变量、验证约束等）。
- `framework-test`：12 个测试（JWT 测试工厂的随机密钥、签发与跨实例拒绝校验；`@FrameworkRedisTest` 的注解组合、容器 Bean 注册与显式 Redis `@ServiceConnection` 连接名；Docker 强制开关）。
- `application`：20 个测试（应用骨架：上下文加载、MockMvc 覆盖分层示例 CRUD/分页、校验与冲突错误码、系统信息接口、Actuator 健康/信息/探针与暴露范围、SM3 开箱可用标准向量）。
- `examples/demo-app`：22 个测试（其中 5 个基于 `@FrameworkRedisTest` 的 Redis 测试需要 Docker，检测不到 Docker 时自动跳过；其余覆盖真实上下文、MockMvc 接口含分页溢出/校验与关闭 JWT 时的端点、JWT 签发/校验端点、脱敏日志、异步 traceId、`JwtTestFactory`、Lombok + MapStruct）。
- CI 使用 JaCoCo 并执行 `bash scripts/verify-coverage.sh` 校验收覆盖率门槛（core 行/分支 90%/80%，starter 85%/75%，application 85%/60%，总计 85%/75%）。

## 8. 许可证

[MIT](LICENSE)。版权所有 (c) 2026 HPNY。
