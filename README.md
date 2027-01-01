# project-framework

A general-purpose Java framework for business services: a plain-Java utility set plus Spring Boot auto-configuration (unified response & exceptions, masked access logs, JWT, Redis helpers and distributed locks).

[English](README.md) | [简体中文](README.zh-CN.md)

## 1. Project layout

```text
project-framework
├── framework-core                     # Plain Java utilities, no Spring dependency
│   ├── .../core/util
│       ├── BigDecimalUtils            # Exact decimal arithmetic, percentages
│       ├── DateTimeUtils              # Date/time parsing, formatting, period boundaries
│       ├── IdCardUtils                # Chinese resident ID + HK/Macau/Taiwan residence permits
│       ├── PassportUtils              # Passport number format check & masking (P2, not verification)
│       ├── MaskingUtils               # Generic keep-head/tail masking primitive
│       ├── BeanMapUtils               # Bean ↔ Map conversion with explicit coercion rules
│       ├── FileUtils                  # Byte/text file IO plus Base64 codec
│       ├── RandomStringUtils          # SecureRandom-based random strings (codes, nonces)
│       ├── IOUtils                    # Stream copy, length-limited read, quiet close
│       ├── ResourceUtils              # Read classpath resources
│       ├── SystemUtils                # PID, JVM/OS info, heap, uptime, local IP
│       ├── HttpUtils                  # JDK HttpClient wrapper: timeouts, safe retry
│       ├── HttpResult                 # Response record (status, body, headers)
│       ├── HttpTransportException     # Transport failure — not an HTTP status
│       ├── HashUtils                  # SHA-256/512, HMAC-SHA256, SM3, constant-time compare
│       ├── AesGcmUtils                # AES-GCM authenticated encryption (random IV)
│       ├── BooleanUtils               # Lenient 1/Y/true/yes/on/t parsing
│       ├── CharUtils                  # Unicode-aware blank check and trim
│       ├── CsvUtils                   # RFC 4180-style CSV read/write, streaming
│       ├── ZipUtils                   # Directory zip/unzip with limits and Zip Slip protection
│       ├── RequestSignUtils           # Canonical request signing and verification
│       ├── AnnotatedFieldUtils        # Annotation-driven field path scan
│       └── BeanDiffUtils              # Deep property diff with paths
│   └── .../core/cache
│       └── CacheService               # Business object cache contract (plain Java)
├── framework-spring-boot-starter      # Auto-configured Spring Boot starter
│   └── .../framework
│       ├── autoconfigure              # Auto-configuration entry point
│       ├── web                        # Unified response, pagination, exceptions, CORS
│       ├── logging                    # @ApiLog, masking, TraceId, access-log aspect
│       ├── http                       # framework.http.* properties + HttpClient bean
│       ├── json                       # JsonUtils (the injected ObjectMapper, one entry point)
│       ├── validation                 # @InArray, @IdCardValid + ValidationUtils
│       ├── jackson                    # @Masked response-field masking
│       ├── security                   # JwtService and its properties
│       ├── cache                      # CacheService implementation (RedisCacheService)
│       ├── redis                      # RedisUtils
│       └── lock                       # @RequestLock / @RequestKeyParam / Lua release
├── framework-test                     # Test support (test scope): @FrameworkRedisTest + JwtTestFactory
├── application                        # Your business app skeleton (runnable, production-shaped)
├── modules/                           # Optional in-repo business modules (see scripts/new-module.ps1)
├── examples/demo-app                  # Runnable example, also the project template
├── scripts/new-project.ps1            # Scaffold a standalone project
├── scripts/new-module.ps1             # Scaffold an in-repo business module
├── docs
│   ├── ARCHITECTURE.md                # Architecture, request flow, extension points, limits
│   ├── DEVELOPMENT.md                 # How to extend: modules, layering, config, publishing
│   ├── SECURITY.md                    # Security measures, defaults, consumer responsibilities
│   └── ROADMAP.md                     # Remaining P1/P2 improvements
└── pom.xml
```

## 2. Quick start

> **Copy-first workflow**: this repository is the long-term *base*; when you start a business project, copy the whole repository and develop in the copy. See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#9-copying-this-repository-as-your-project-base) for what to keep, delete and rename.

Requirements: **JDK 17+**. Maven does **not** need to be installed — the repository ships a Maven Wrapper pinned to Maven 3.9.9, so use `./mvnw` for every command below (Windows PowerShell: `.\mvnw.cmd`). Every push is verified by GitHub Actions on a JDK 17/21 matrix. The example does not need a running Redis unless you actually exercise Redis features.

```powershell
cd project-framework

# Run all tests and install into the local Maven repository
./mvnw clean install

# Start the example (run from the repository root — the Maven Wrapper lives here)
./mvnw -pl examples/demo-app spring-boot:run

# ...or run the packaged jar directly
java -jar examples/demo-app/target/framework-example-3.0.0.jar
```

`install` is required once: the runnable modules depend on the sibling `framework-*` artifacts, so a fresh clone must publish them to the local repository before `spring-boot:run` can resolve them.

Exercise the endpoints:

```powershell
# 1) Greeting + request tracing
Invoke-RestMethod "http://localhost:8080/api/demo/hello?name=demo"

# 2) Masked access log (the response never echoes the password or token)
$body = @{
  username = "alice"
  password = "SuperSecret123!"
  token    = "Bearer abc.def.ghi"
  remark   = "visible-note"
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/echo" `
  -ContentType "application/json" -Body $body

# 3) Unified business exception, validation and pagination
Invoke-RestMethod "http://localhost:8080/api/demo/business-error"
Invoke-RestMethod "http://localhost:8080/api/demo/page?pageNumber=1&pageSize=2"

# 404 for an unknown path (unified error body, not a stack trace)
Invoke-RestMethod "http://localhost:8080/api/demo/not-found" -ErrorAction SilentlyContinue

# 4) RedisUtils and @RequestLock (a reachable Redis is required)
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/redis?key=greeting&value=hello"
Invoke-RestMethod "http://localhost:8080/api/demo/redis?key=greeting"
Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/lock?orderId=order-1"

# 5) JwtService (endpoints exist only when framework.jwt.enabled=true and a valid secret is configured)
$token = (Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/demo/jwt/token?subject=alice").result.token
Invoke-RestMethod "http://localhost:8080/api/demo/jwt/verify?token=$token"
```

Expected response shape:

```json
{
  "code": "10000",
  "message": "操作成功",
  "result": {
    "message": "Hello, demo!",
    "traceId": "generated when the client does not send one",
    "serverTime": "2026-12-30 15:30:00"
  }
}
```

Console and file logs carry the `traceId`, e.g. `api_call outcome=success target=DemoController.echo ...`. By default the example writes a rolling INFO file plus a separate ERROR file.

## 3. Extending as a project base

This repository is meant to be both the framework **and** the place where your projects grow. There are three ways to extend it; pick one and stay consistent.

### 3.1 Write business code inside `application/`

`application/` (`project-application`) is a runnable, production-shaped Spring Boot app skeleton: layered packages (`web` / `service` / `repository` / `model` / `mapper`), multi-profile configuration, unified response and access logging already wired. Start it and replace the sample feature with your own:

```powershell
cd project-framework
.\mvnw.cmd install -DskipTests        # once: publish the framework modules to the local repository
.\mvnw.cmd -pl application spring-boot:run

# health/version probe and a sample paginated endpoint
Invoke-RestMethod "http://localhost:8080/api/v1/system/info"
Invoke-RestMethod "http://localhost:8080/actuator/health"
# optional API docs: .\mvnw.cmd -pl application -Popenapi spring-boot:run (no -am)
Invoke-RestMethod "http://localhost:8080/v3/api-docs"
Invoke-RestMethod "http://localhost:8080/api/v1/examples?pageNumber=1&pageSize=10"
```

Never add `-am` to `spring-boot:run`: it is a direct goal invocation and runs on every reactor project, which fails on the framework libraries (they have no main class).

Profiles: `application.yml` holds shared defaults, `application-dev.yml` and `application-prod.yml` override environment-specific values (`SPRING_PROFILES_ACTIVE=prod` in production). Secrets are read from environment variables — never commit them.

### 3.2 Add a Maven business module

Use the in-repo scaffolder to add a module under `modules/` (registered in the root POM automatically):

```powershell
.\scripts\new-module.ps1 `
  -ArtifactId order-service `
  -PackageName com.example.orders `
  -Description "Order domain"

.\mvnw.cmd -pl modules/order-service -am test
```

The generated module inherits the root POM (Java 17, compiler `-parameters`, MapStruct/Lombok annotation processors, dependency management) and depends on `framework-spring-boot-starter`. Add `com.hpny:order-service` to `application/pom.xml` to serve its endpoints from the app skeleton.

### 3.3 Generate a standalone project

When the new project must live in its own repository, generate it from the template instead (see section 3.4).

### 3.4 Standalone project scaffolding

Install the framework once:

```powershell
cd project-framework
./mvnw install
```

Then generate a standalone project:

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

The generated project has no Maven Wrapper, so it needs a local Maven 3.9+ installation. (The in-repository modules and `application/` use the repository's own `./mvnw`.)

The script:

1. Generates a standalone POM from `examples/demo-app` (depending on `framework-spring-boot-starter`, `framework-test` in test scope, and pre-configured with MapStruct 1.6.3 and Lombok). Because the starter's Web / Validation / AOP / Redis dependencies are `optional`, the template declares `spring-boot-starter-web`, `-validation`, `-aop` and `-data-redis` explicitly.
2. Rewrites the package path, main class name and application name — `DemoApplication` becomes `OrderServiceApplication`.
3. Copies the example endpoints, tests and the recommended `logback-spring.xml`.
4. Produces a project that builds and tests out of the box; delete the example endpoints and tests to get a clean service.

Generated projects come with **MapStruct 1.6.3 + Lombok** pre-configured: `@Mapper(componentModel = "spring")` and `@Data` / `@Getter` / `@Setter` compile with no extra steps. `EchoView` (Lombok-generated accessors) and `EchoMapper` (MapStruct) in `examples/demo-app` are the working sample; `EchoMapperIntegrationTest` verifies the generated mapper bean is injectable and never maps `password` / `token` into the response. Annotation processors are centralised in the **root POM** (`maven-compiler-plugin` `pluginManagement`) in the order **lombok → lombok-mapstruct-binding → mapstruct-processor → spring-boot-configuration-processor** (do not reorder — MapStruct must see Lombok's generated accessors; the last one produces `@ConfigurationProperties` metadata). Once `annotationProcessorPaths` is configured, javac runs only the processors listed there, so any future processor must be added — preferably to the root POM, because a module that redeclares the list **replaces** the parent's rather than extending it. The generated standalone project keeps its own copy of this order. To drop MapStruct or Lombok, delete the matching POM dependencies and the sample mapper; in the base, also trim the root POM processor list.

> To share the framework across a team or machines, publish `framework-spring-boot-starter` and `framework-core` to an internal Maven repository and point `<framework.version>` at the published version.

Full layering conventions, auto-configuration extension points, configuration hierarchy and checklists: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) ([中文](docs/DEVELOPMENT.zh-CN.md)).

## 4. Capabilities

### 4.1 framework-core (plain Java)

| Utility | What it does | Notes and contracts |
| --- | --- | --- |
| `BigDecimalUtils` | `add/sub/mul/div/round` with both `double` and `BigDecimal` overloads, percentages, parsing; `format` (grouping / scientific switch), `formatPercent`, grouped `percentText` | Converts `double` via `BigDecimal.valueOf` to avoid binary floating-point error; division by zero and negative scale fail fast; formatting uses `Locale.ROOT` (`.` / `,`), HALF_UP, scientific notation rounds significant digits |
| `BooleanUtils` | Lenient boolean parsing: `true/1/y/yes/on/t` and `false/0/n/no/off/f`, case-insensitive and Unicode-whitespace tolerant | `parse` returns null for blank and throws `IllegalArgumentException` for unknown text; `parseBoolean(value, defaultValue)` falls back to the default |
| `DateTimeUtils` | Parsing/formatting, day/week/month/quarter/half-year boundaries, age, days and full weeks | Strict parsing — an invalid date such as `2024-02-30` throws `DateTimeParseException` instead of being silently corrected; blank input returns `null`; `age` returns `int` and throws on `null` or a reversed range, `daysInclusive` throws when `end < start` (instead of silently returning `0`), and `format` validates the pattern even when the date is `null` |
| `IdCardUtils` | Chinese resident ID and HK/Macau/Taiwan residence permits: 15/18-digit validation, birth date, gender, age, 15→18 conversion, masking | Strict date validation; Unicode-aware trimming (ideographic space U+3000 and NBSP U+00A0 are stripped too) plus upper-casing; supports the 81/82/83 permit prefixes (same structure and algorithm as the resident ID, so no extra branch); `mask` accepts only valid numbers and throws otherwise |
| `MaskingUtils` | Generic keep-head/tail masking (`maskHeadTail`) | The primitive extracted from `IdCardUtils.mask` and reused by every document utility; masks every character in the hidden range, masks the whole value when head+tail would cover it, and never leaks original non-asterisk characters from masked positions |
| `BeanMapUtils` | Bean ↔ `Map<String,Object>` conversion | Built on the JDK `Introspector`, so it follows JavaBeans semantics (readable properties only — no static, transient or computed fields); `beanToMap(bean, true)` keeps nulls; `mapToBean` coerces between numbers and `String` and **throws on incompatible types instead of silently dropping data** |
| `AnnotatedFieldUtils` | Collect `path → value` for fields carrying a given annotation, across nested beans, collections, maps, arrays and superclass fields | Paths look like `customer.email` / `items[0].price` / `map[key]`; identity-based visited set handles cycles and shared references once; null annotated fields are kept; depth cap 32; JDK types are not reflected into |
| `BeanDiffUtils` | Deep property comparison returning `Difference(path, before, after)` items | Paths start with `$`; supports beans / lists / sets / maps / arrays; different `Map`/`List`/`Set` implementations are compared structurally (arrays still require the same array type); type mismatches and null vs non-null are reported as differences rather than thrown; cycles are deduplicated by object pair; collections report `.size`, arrays `.length` |
| `FileUtils` | Byte/text file IO, Base64 codec, human-readable size, streaming `copy(Path/OutputStream/InputStream)` and `forEachLine` | Built on `Files` and `java.util.Base64` — **not** `sun.misc.BASE64Encoder`; writes create parent directories automatically; large files take the streaming path and are never fully loaded |
| `CsvUtils` | UTF-8 CSV read/write (`write` / `read`, plus streaming row consumption) | CRLF record separator; fields containing commas, double quotes, CR or LF are quoted and inner quotes doubled; supports multi-line fields, LF/CR, UTF-8 BOM; unclosed quotes throw `IOException`; empty rows and single empty fields are distinguishable |
| `ZipUtils` | Directory zip / unzip (`zipDirectory` / `unzip`, `ZipLimits`) | Streaming copy, never loads the whole archive; unzip applies default limits (10,000 entries / 100 MiB per entry / 1 GiB total, override with `unzip(zip, target, limits)`), writes via a temporary file before replacing, rejects Zip Slip, invalid names and existing symlinks; `zipDirectory` skips symlinks and the target archive itself |
| `RandomStringUtils` | Secure random strings: `alphanumeric` / `numeric` / `letters` | Uses `SecureRandom`, not `java.util.Random` (predictable, so useless for verification codes or tokens); documented as **not** a key generator |
| `IOUtils` | Stream copy (with or without a byte limit), `readBytes` (with or without a cap), `readText`, `closeQuietly` | Streams are **never closed by the utilities** — the caller owns them; the length-limited read is an anti-OOM guard that fails fast with the limit in the message |
| `ResourceUtils` | Read classpath resources: `readBytes` / `readText` / `exists` / `toUri` / `openStream` | Resolution order is context ClassLoader → own ClassLoader → system, so it works in plain apps, Spring Boot fat jars and nested loaders alike; leading slashes are accepted |
| `SystemUtils` | `pid`, `javaVersion`, `jvmName`, `osName`, `osArch`, `availableProcessors`, heap figures, `uptimeMillis`, `startedAt`, `localIp` | `localIp` falls back to scanning network interfaces when `getLocalHost` fails (common in containers) and returns `Optional.empty()` rather than throwing |
| `HttpUtils` | Thin wrapper over the JDK `HttpClient`: `get` / `postJson` / `postForm` / `send` / `getWithRetry` / `sendWithRetry`, plus `newClient()` and a shared `defaultClient()` | Recommended defaults: **3 s connect / 10 s request timeout, no redirect following, no automatic retry**. `sendWithRetry` only accepts idempotent methods (GET/HEAD/OPTIONS) and only retries transport failures or 408/429/502/503/504 — retrying a POST can double-charge, and 500 is usually deterministic. A non-2xx status is a `HttpResult`, **not** an exception; only transport failures throw `HttpTransportException`. No circuit breaker — use resilience4j/Sentinel |
| `HttpResult` / `HttpTransportException` | Response record (`statusCode`, `body`, `headers`, `isSuccess()`, `header()`) and the transport-level exception | `body` is text only (binary responses: use `HttpClient` directly); a null body is normalised to `""` |
| `PassportUtils` | Passport number format check and masking (`isValid`/`normalize`/`mask`) | P2 placeholder: a passport number has no check digit and embeds no birth date or gender, so this **can only check format and character set, never authenticity**; delete the class if you do not need it |
| `HashUtils` | SHA-256, SHA-512, HMAC-SHA256, SM3 and constant-time comparison, each with `String` and `byte[]` overloads | Fixed UTF-8; no MD5; `byte[]` overloads digest binary data directly instead of round-tripping through a String (which silently replaces invalid UTF-8 with U+FFFD); null arguments always throw `NullPointerException`; SM3 is a digest primitive, not a keyed signature. BouncyCastle is already declared by `application` and the standalone-project template, so copied projects get SM3 out of the box; only a bare `framework-core` consumer must add it |
| `RequestSignUtils` | Request signing flow: `canonicalString` / `sign` / `verify` | Canonical string = upper-case method, path, natural-sorted URL-encoded `k=v&...`, timestamp, nonce separated by \n; lower-case hex HMAC-SHA256; constant-time verification; CR/LF rejected in method/path/timestamp/nonce/param names |
| `AesGcmUtils` | AES-128/192/256-GCM, Base64 helpers, random key generation | A fresh random 12-byte IV and a 128-bit auth tag per encryption; the key is managed entirely by the caller and the framework ships no default key |

Document-utility boundary: **only "structured" documents are covered** — those that carry a check digit and embed a birth date and a gender digit (resident ID, residence permits). Opaque strings such as passports or travel permits are deliberately out of `IdCardUtils`, otherwise callers would mistake a format check for a validated identity. Authenticity must ultimately come from a third-party identity-verification service.

### 4.2 framework-spring-boot-starter

| Package | Component | Description |
| --- | --- | --- |
| `web` | `ApiResponse<T>` | Unified `code / message / result` envelope |
| `web` | `ErrorCode`, `CommonErrorCode`, `BusinessException` | Error-code contract and exception; `ErrorCode.fromCode(enumType, code)` returns `Optional` (empty for unknown/null), `requireFromCode` throws `IllegalArgumentException` for unknown codes |
| `web` | `GlobalExceptionHandler`, `ValidationExceptionHandler` | Handles business exceptions, Bean Validation, type/parameter errors, content negotiation (406), upload size (413), async timeout (503), 404/405/415 and unknown exceptions; never leaks a stack trace to the client; `ConstraintViolationException` is handled by the separate `ValidationExceptionHandler` (not loaded without validation) |
| `web` | `PageQuery`, `PageResult<T>`, `PageUtils` | 1-based page numbers; 1–200 per page; whitelisted sort columns; converts to/from Spring Data `Page`/`Pageable` |
| `logging` | `@ApiLog`, `ApiLogAspect` | Opt-in access logging on a class or method; records target, HTTP method, URI, elapsed time, named masked arguments and result; `@ApiLog(level = ApiLog.Level.DEBUG)` configures the success-path level per endpoint (TRACE/DEBUG/INFO/WARN) and skips sanitization when that level is disabled; logging failures never affect the business result or original exception |
| `logging` | `LogSanitizer` | Masks sensitive parameter/field names, including nested forms such as `user[password]`; masks high-confidence content shapes (`sanitizeText`) inside every string leaf and error summary — compact JWT, Bearer tokens, PEM private keys and `password=`/`token:` key-value text; single-pass streaming masking (`SanitizingJsonGenerator`) with final string truncated to `max-payload-length`; `sanitizeJson` / `sanitizeForm` / `sanitizeQuery` feed HTTP logging; files and streams are recorded as type or length only |
| `logging` | `TraceIdFilter` | Generates or passes through a safe `X-Request-Id`, writes it to MDC and the response header, and restores MDC afterwards |
| `logging` | `MdcTaskDecorator` | Propagates MDC (`traceId` etc.) across thread pools and restores the worker's previous context; registered as a bean, auto-applied to Spring Boot's default task executor so `@Async` logs keep the traceId |
| `security` | `JwtService`, `JwtProperties`, `JwtTokenException` | Config-injected HS256 JWT issuing and validation; enforces issuer, audience, algorithm, expiry and required claims; tokens carry `kid` (`framework.jwt.kid`, default `primary`), `previous-keys` enables smooth key rotation (old keys verify only, legacy tokens without `kid` still accepted) |
| `cache` | `CacheService`, `RedisCacheService` | Business object cache contract over JSON: `get` / `put` / `evict` / `getOrLoad`; `getOrLoad` loads once per key under in-process concurrency; optional auto-configuration, with `RedisUtils` kept for low-level commands |
| `redis` | `RedisUtils` | Trimmed Redis operations plus Jackson-backed JSON object read/write; `hGet` returns `String`, `hGetAll` returns `Map<String,String>`; `getObject` / `getList` overloads with `deleteOnFailure` delete a corrupt key and return null (default still throws) |
| `lock` | `@RequestLock`, `@RequestKeyParam`, `RequestLockAspect` | Redis `SET NX` locking with Lua compare-and-delete release; lock keys use a v2 canonical length-prefixed encoding (Map/Set/field order independent) hashed with SHA-256, so raw parameter values never enter Redis keys; `delimiter` is kept only for source compatibility |
| `validation` | `@InArray` | Restricts a value to a fixed set; `ignoreCase` and `allowBlank` are configurable, and `allowBlank=false` rejects `null` and blanks too |
| `validation` | `@IdCardValid` | Declarative ID/residence-permit validation; delegates to `IdCardUtils`, so the rules never drift apart |
| `validation` | `ValidationUtils` | Programmatic validation with **group support**; `validate` throws `BusinessException` carrying the same `field: message` format as `GlobalExceptionHandler`, and `violations` returns the raw set for custom handling |
| `json` | `JsonUtils` | Single entry point for JSON; injects the container's **one** `ObjectMapper`, so it is byte-for-byte consistent with `RedisUtils` and cannot drift into a different date/null/unknown-field policy |
| `http` | `FrameworkHttpProperties`, `HttpClient` bean, `SanitizedHttpClient` | A shared, pooled client configured by `framework.http.*`. Only client-level settings live in config (`connect-timeout`, `follow-redirects`) — per-request timeout and retry count stay at the call site, because a setting in config that never takes effect is worse than no setting. With `framework.http.logging.enabled=true`, the `HttpClient` bean is decorated by `SanitizedHttpClient`, which logs sanitized outbound request/response exchanges |
| `jackson` | `@Masked` + `MaskType` | Masks a field **in the API response** (`ALL` / `MOBILE` / `ID_CARD`); the value is never mutated, so the same entity can still be persisted |

> **Dependency governance (3.1.0)**: `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-aop` and `spring-boot-starter-data-redis` are now `optional` in the starter and are no longer forced on consumers. Projects using unified response/global exceptions/CORS/TraceId/log masking, `@InArray`/`@IdCardValid`/`ValidationUtils`, `@ApiLog`/`@RequestLock`, or `RedisUtils`/`CacheService` declare the matching starter explicitly (`examples/demo-app` and the scaffold template declare all four). A non-web app needs only the starter; auto-configuration degrades quietly by classpath condition. See section 12 of [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

### 4.3 framework-test

A standalone test-support module, consumed with **test scope**. JUnit, Spring Boot Test and Testcontainers come with it onto the test classpath only and never reach production dependencies.

| Component | Description |
| --- | --- |
| `@FrameworkRedisTest` | One annotation boots a real Redis: Testcontainers (default image `redis:7-alpine`) plus Spring Boot's `@ServiceConnection(name = "redis")`, so `RedisUtils` / `CacheService` / `@RequestLock` connect to the container automatically; without Docker the test is skipped by default, while `-Dframework.test.redis.require-docker=true` makes it fail loudly (used by CI) |
| `JwtTestFactory` | Generates a fresh 32-byte random secret per call and provides ready-to-use `JwtProperties` / `JwtService` instances, so tests never hard-code keys |

## 5. Usage

### 5.1 Unified response and business exceptions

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

Built-in error codes and their HTTP status:

| Code | Meaning | HTTP |
| --- | --- | --- |
| `10000` | Success | 200 |
| `10400` | Bad request parameters | 400 |
| `10401` | Unauthenticated or invalid credential | 401 |
| `10403` | Forbidden | 403 |
| `10404` | Resource not found | 404 |
| `10405` | Method not supported | 405 |
| `10406` | Requested response format not supported | 406 |
| `10409` | Conflict | 409 |
| `10413` | Request payload too large | 413 |
| `10415` | Unsupported media type | 415 |
| `10429` | Too many requests, please retry later | 429 |
| `10500` | Internal error, please contact the administrator | 500 |
| `10503` | Service temporarily unavailable, please retry later | 503 |

Custom error codes:

```java
public enum OrderErrorCode implements ErrorCode {
    ORDER_LOCKED("20001", "订单已锁定，不能修改", 409);
    // constructor, getCode/getMessage/getHttpStatus omitted
}
```

### 5.2 Logging: explicit annotation + automatic masking

```java
@PostMapping("/orders")
@ApiLog
public ApiResponse<OrderView> create(@Valid @RequestBody CreateOrderRequest request) {
    return ApiResponse.success(orderService.create(request));
}
```

- `@ApiLog` works on a method or on a whole controller; `@ApiLog(args = false, result = false)` reduces logging of sensitive or oversized content.
- Masked by default: password variants, `token` / `accessToken` / `refreshToken`, `authorization`, `secret`, `secretKey` / `accessKey` / `apiKey`, `idCard`, `mobile` / `phone`, `bankCard`, `cvv` / `pin`, one-time codes (`smsCode`, `verifyCode`, `otp`, `captcha`), and more — extend with `extra-sensitive-keys`.
- `byte[]` is logged as `byte[n]`; `MultipartFile` as file name and size only; servlet request/response, `BindingResult` and streams are never expanded.
- The log template never records raw headers, tokens, query strings or file contents. `@ApiLog` logs INFO on success, WARN on business failure, and ERROR with a stack trace (server-side only) on unexpected errors.
- JWT validation failures at DEBUG emit `jwt_validation_failed reason=... kid=... fingerprint=...` without the token or claim values; `reason` is one of `expired`, `malformed`, `bad-signature`, `unsupported`, `missing-claim`, `invalid`, `missing-token`, and `fingerprint` is the first 12 lowercase hex chars of `SHA-256(token)`. Error summaries in `@ApiLog` also append the direct cause's simple class name, never its message.
- Controlled local debugging: set `framework.logging.api.debug-raw-keys: [token]` and activate the `dev` or `local` profile. Only exact-matching parameter/result fields whose values are String/CharSequence/Character (including `token`) are logged raw; every other field remains masked. On other profiles the setting is ignored with a warning, and when active startup logs a warning. Never enable it in production.
- Reuse `examples/demo-app/src/main/resources/logback-spring.xml` as a starting point: console + rolling INFO file + separate ERROR file, each line carrying `[traceId=...]`. The starter ships no `logback-spring.xml` so it never overrides your logging setup.

### 5.3 JWT (disabled by default)

```java
@Autowired
private JwtService jwtService;

String token = jwtService.createToken("alice", Collections.singletonMap("tenant", "org-1"));
Claims claims = jwtService.parse(token);      // throws JwtTokenException (HTTP 401) on failure
String subject = jwtService.getSubject(token);
boolean ok = jwtService.validateToken(token, "alice");
```

Enable it (environment variables recommended, never commit the secret):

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

- The secret must be **Base64-encoded random bytes of at least 32 bytes**; startup fails if it is missing, malformed or too short.
- Validation always uses HS256 and checks `iss`, `aud`, `exp`, `sub`, `jti` and `iat`; extra claims cannot override these reserved names.
- The service is **stateless**: it ships no login endpoint, refresh token, revocation or authorisation. For "logout means invalid", maintain a `jti` blacklist in Redis on your side and enforce it in a filter or Spring Security.
- For verification troubleshooting without logging the token: enable DEBUG for `com.hpny.framework.security.JwtService` and inspect the safe `jwt_validation_failed` event (failure reason, sanitized `kid`, token fingerprint). To parse a token locally, use `-Dspring.profiles.active=dev`/`local` with `framework.logging.api.debug-raw-keys: [token]`; however the debug log will contain the raw token, so only do this on a local machine.

### 5.4 Cache, Redis and duplicate-submit protection

```java
@Autowired
private CacheService cache;

// Write a JSON object that expires after 5 minutes (null ttl means no expiry; prefer a TTL)
cache.put("order:1:snapshot", snapshot, Duration.ofMinutes(5));

// Read; returns null on a miss
OrderSnapshot cached = cache.get("order:1:snapshot", OrderSnapshot.class);

// Load on a miss and write back; concurrent misses for one key call the loader once in-process
OrderSnapshot loaded = cache.getOrLoad("order:1:snapshot", OrderSnapshot.class,
        Duration.ofMinutes(5), () -> orderRepository.load(orderId));

cache.evict("order:1:snapshot");
```

```java
// Low-level commands still go through RedisUtils: Hash / List / Set / ZSet, increments, getTemplate()
@Autowired
private RedisUtils redisUtils;

redisUtils.set("order:1:status", "PAID", 30, TimeUnit.MINUTES);
OrderSnapshot snapshot = redisUtils.getObject("order:1:snapshot", OrderSnapshot.class);
```

- Business object caching prefers `CacheService`: a plain-Java interface in `framework-core` with the
  `RedisCacheService` implementation in the starter. `RedisUtils` stays public and un-deprecated as the
  low-level command entry point.
- Values are stored as JSON, reusing `RedisUtils` and the same container `ObjectMapper`; a miss returns
  `null`. The load-once guarantee of `getOrLoad` holds only **within one JVM** — multiple instances may
  each load once. The framework does not ship Caffeine / a second-level cache; override the
  `CacheService` bean when hot-key caching is really needed.
- When a cached value cannot be deserialized, `get` throws `IllegalStateException`; `getOrLoad` deletes
  the key and reloads it as a miss.

```java
@PostMapping("/orders/{orderId}/submit")
@RequestLock(prefix = "order-submit", expire = 10)
public ApiResponse<Void> submit(@RequestKeyParam("orderId") Long orderId) {
    // Only one concurrent submit per orderId gets in; duplicates get 429 / 10429
    return ApiResponse.success();
}
```

- The lock is Redis `SET key value NX EX`; the `finally` block releases it through a Lua script that deletes only the value this invocation owns, so another caller's lock is never removed.
- The lock is **not renewed and not reentrant**: `expire` must exceed the normal execution time, otherwise concurrent execution becomes possible once the TTL lapses; nesting the same lock self-blocks until the TTL expires.
- `RedisUtils` / `@RequestLock` require a reachable Redis and `spring.data.redis.*` configuration. Merely depending on the starter, or running the example, does not connect to Redis.

### 5.5 Pagination

```java
@GetMapping("/orders")
public ApiResponse<PageResult<OrderView>> list(@Valid PageQuery query) {
    Pageable pageable = PageUtils.toPageable(query, allowedSortFields); // whitelist check
    Page<Order> page = orderRepository.findAll(pageable);
    return ApiResponse.success(PageUtils.toPageResult(page));
}
```

- Page numbers start at **1**; the default `pageSize` is 10 and the maximum is 200.
- Always pass a sort-column whitelist. Without one, the column must start with a letter and may then contain letters, digits, underscores and dots.

### 5.6 Test support (framework-test)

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

- `@FrameworkRedisTest` uses the `redis:7-alpine` image by default; override it with the system property `-Dframework.test.redis.image=redis:7.4-alpine`. It requires a working Docker daemon on the machine or in CI; when none is detected, tests annotated with it are skipped instead of failing. Set `-Dframework.test.redis.require-docker=true` in CI to make a missing Docker daemon fail the build instead of silently skipping; the bundled workflow does this after a `docker info` preflight.
- It already includes `@SpringBootTest` (default `MOCK` environment). For `RANDOM_PORT`, add `@SpringBootTest(webEnvironment = ...)` directly on the test class as well.
- `JwtTestFactory` generates a new random secret on every call. To inject the secret into a Spring context, capture one `randomSecret()` in a variable first and pass it to `@DynamicPropertySource`.
- Testcontainers is a regular dependency of `framework-test` (not `optional`), so consumers add nothing else. Because the module is used in test scope only, it never enters production artifacts.

### 5.7 Sanitized outbound HTTP request/response logging

```yaml
framework:
  http:
    logging:
      enabled: true
```

```java
@Autowired
private HttpClient httpClient;

// Use the injected httpClient; overloads without a client use HttpUtils.defaultClient() and bypass the logging wrapper
HttpResult result = HttpUtils.postJson(httpClient, "https://api.example.com/orders",
        "{\"orderId\":1,\"password\":\"secret\"}");
```

A log line looks like:

```text
http_call outcome=success method=POST uri=https://api.example.com/orders?token=*** elapsedMs=128 status=200 reqBody={"orderId":1,"password":"***"} respBody={"accessToken":"***"}
```

- Enabled only by `framework.http.logging.enabled=true` (off by default). When enabled, the auto-configured `HttpClient` bean is the `SanitizedHttpClient` decorator; business code does not change, and both `send` and `sendAsync` are covered.
- **Only calls made through the injected `HttpClient` bean are covered.** The no-client overloads `HttpUtils.get(url)` / `postJson(url, body)` / `postForm(url, form)` use `HttpUtils.defaultClient()` internally and bypass the logging wrapper; use `HttpUtils.get(httpClient, url)` and friends when logs are needed. RestTemplate, WebClient and OkHttp are out of scope.
- Only structured types are logged after sanitization: `application/json` (including `+json`) and `application/x-www-form-urlencoded`. `text/plain`, XML, multipart and binary bodies are only recorded as `[content-type=..., body not logged]`.
- Request/response bodies larger than `max-body-length` are skipped as a whole and recorded as `[body too large: >N bytes]` — never truncated before sanitization. Malformed JSON is recorded as `[unparseable json, length=N]`.
- Query parameters in the URI are masked by name (`token=***` etc.); request/response headers are not logged by default, and with `log-headers=true` sensitive headers such as `Authorization`, `Cookie`, `Set-Cookie` and `*token*` are replaced with `***`.
- Transport exceptions are never swallowed or re-typed; a separate `http_call outcome=error` summary is logged without bodies, and any logging failure never affects the call result.

## 6. Configuration

```yaml
framework:
  web:
    cors:
      enabled: false                         # off by default
      allowed-origin-patterns: []            # required when enabled, e.g. https://admin.example.com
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
      # Local troubleshooting only: honored solely under the dev/local profile
      # debug-raw-keys: [token]
  jwt:
    enabled: false                           # off by default
    # secret: ${FRAMEWORK_JWT_SECRET}       # required when enabled: Base64, >= 32 bytes after decoding
    kid: primary                             # current signing key id, written to the JWT header
    previous-keys: []                        # rotation grace: [{kid: old, secret: ...}], verify only
    issuer: project-framework
    audience: web
    expiration: 12h
    clock-skew: 30s                          # 0-300 seconds
  http:
    connect-timeout: 3s                      # connect timeout
    follow-redirects: false                  # do not follow redirects
    logging:
      enabled: false                         # off by default: sanitized outbound HTTP logging
      log-headers: false                     # request/response headers not logged by default
      log-request-body: true                 # JSON / x-www-form-urlencoded only
      log-response-body: true
      max-body-length: 2048                  # bodies over this size are skipped entirely
```

Notes:

- CORS is not registered by default; when enabled you must set `allowed-origin-patterns`, and any pattern containing `*` (`*`, `https://*.example.com`, ...) is rejected when `allow-credentials=true` (startup fails).
- `framework.logging.api.enabled=false` skips registering the access-log aspect; `framework.logging.trace-id.enabled=false` skips the tracing filter.
- Arguments and results longer than `max-payload-length` are truncated with a marker appended.
- `framework.logging.api.debug-raw-keys` is a local-debug allowlist and takes effect only when active/default profiles include `dev` or `local`; it is ignored with a warning otherwise. Matching applies to exact field names of String/CharSequence/Character values; containers and special objects remain masked.
- With `framework.http.logging.enabled=true`, the `HttpClient` bean is a `SanitizedHttpClient` decorator; a user-defined `HttpClient` bean still wins (wrap it with `SanitizedHttpClient` yourself).
- To replace the unified response or exception handling, declare your own bean: every framework bean carries `@ConditionalOnMissingBean` and yields. The single exception is `traceIdFilter` — set `framework.logging.trace-id.enabled=false` and register your own filter to keep control of ordering.
- See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for extension points, the request pipeline and limits. A Chinese version is available at [docs/ARCHITECTURE.zh-CN.md](docs/ARCHITECTURE.zh-CN.md).

**Read [docs/SECURITY.md](docs/SECURITY.md) before going live.** A Chinese version is available at [docs/SECURITY.zh-CN.md](docs/SECURITY.zh-CN.md).

For remaining improvements and their priority, see [docs/ROADMAP.md](docs/ROADMAP.md).

## 7. Tests

```powershell
./mvnw test
```

- `framework-core`: 194 tests (numeric precision, exact integer coercion, Unicode whitespace, ID/passport validation, masking, digests and AES-GCM, bean↔map, annotated-field scanning and structural deep diff across container implementations, cycles, streaming file IO, CSV round-trip, zip limits / Zip Slip / symlinks, request signing, secure random strings, classpath resources, system info, HTTP calls/retries, and more).
- `framework-spring-boot-starter`: 278 tests (pagination and overflow handling, unified exceptions including method validation / request binding / `ResponseStatusException`, auto-configuration conditionals and fallback clients, named-argument log masking, sensitive text-pattern masking, nested sensitive names and failure fallback, `debug-raw-keys` profile policy and raw-value rules, JWT validation-failure diagnostics (reason/kid/fingerprint) and log capture, `@ApiLog` failure isolation, MDC across threads, JWT kid/rotation/required-claims and constructor validation, cache abstraction, Redis return types and delete-on-failure, CORS validation, sanitized outbound HTTP logging/cancellation/delegation, canonical hashed request-lock keys, JSON generator masking invariants, validation constraints, and more).
- `framework-test`: 12 tests (random secrets, issuing and cross-instance rejection in `JwtTestFactory`; annotation composition, container-bean registration and explicit Redis `@ServiceConnection` name of `@FrameworkRedisTest`; Docker requirement toggle).
- `application`: 20 tests (application skeleton: context loading, layered sample CRUD/pagination via MockMvc, validation and conflict codes, system info endpoint, Actuator health/info/probe and exposure checks, out-of-the-box SM3 vectors).
- `examples/demo-app`: 22 tests (5 `@FrameworkRedisTest`-based Redis tests need Docker and are skipped when none is detected; the rest cover the real context, MockMvc endpoints including pagination overflow/validation and disabled JWT endpoints, JWT issue/verify endpoints, masked logs, async traceId, `JwtTestFactory`, Lombok + MapStruct).
- JaCoCo coverage reports are produced in CI and checked by `bash scripts/verify-coverage.sh` (core line/branch 90%/80%, starter 85%/75%, application 85%/60%, total 85%/75%).

## 8. License

[MIT](LICENSE). Copyright (c) 2026 HPNY.
