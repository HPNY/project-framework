# Roadmap

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

Capabilities already shipped are listed in [README](../README.md). This file tracks what is **not done yet**.

## P1 — Completed this round

Both P1 items were reviewed and are now implemented.

### 1. `DateTimeUtils` contracts — now throw with specific messages

| Method | Before | Now |
| --- | --- | --- |
| `age(birthDate, onDate)` | `null` input → returns `null`; reversed → generic message | `null` → `NullPointerException` naming the argument; reversed → `IllegalArgumentException` with both dates; return type `Integer` → `int` |
| `daysInclusive(start, end)` | `end < start` → silently returns `0` | throws `IllegalArgumentException` naming both dates |
| `fullWeeks` | inherited the silent `0` | same exception via `daysInclusive` |
| `format(date, pattern)` | `date == null` skipped pattern validation | pattern is validated first; a null date still returns `null` once the pattern is valid |

Deliberately kept: `parseDate` / `parseDateTime` still return `null` for blank input. That is a
documented contract ("no value", not "bad value"), not a silent failure, and changing it would
break every caller doing `if (parsed != null)`.

**Breaking**: `age` now returns `int` and throws where it used to return `null` or a generic
message; `daysInclusive` throws where it used to return `0`. This needs a major version bump.

### 2. `@ConditionalOnBean` chain — mandatory collaborators now fail fast

`LogSanitizer` no longer carries `@ConditionalOnBean(ObjectMapper.class)` and `ApiLogAspect` no
longer carries `@ConditionalOnBean(LogSanitizer.class)`. Both take the collaborator as a required
parameter, so a missing dependency fails the context with a clear message instead of silently
disabling access logging.

`RedisUtils` and `RequestLockAspect` keep `@ConditionalOnBean(StringRedisTemplate.class)` — that
condition is **intentional**, because Redis is genuinely optional. The rule is now: *can the
framework still work without it?* Yes → conditional; no → required.

## Decisions on the external review

An external review proposed a batch of additions. Verdicts:

| Suggestion | Verdict | Reasoning |
| --- | --- | --- |
| Write our own `StringUtils` | **Rejected** | Java 17 already provides `isBlank` / `strip` / `repeat`; on the starter side Spring's `StringUtils` is used directly; `framework-core` deliberately has no Spring dependency. Convention only, no new code. |
| Write our own `CollectionUtils` | **Rejected** | `Collection.isEmpty()` plus the Stream API already covers grouping, union and difference. Same reasoning as above. |
| `BeanUtils.copyProperties` | **Rejected as a recommendation** | Reflection-based copying is slow and fails silently on name/type mismatch, and it shallow-copies. Documented guidance instead: hand-written setters for few fields, MapStruct for many. |
| `BeanMapUtils` performance note | **Done** | Measured and fixed — see below. |
| `IOUtils` (stream copy, length-limited read, quiet close) | **Done** | Pure Java, zero dependencies, and a genuine gap (length-limited read is an anti-OOM guard). |
| `ResourceUtils` (read classpath resources) | **Done** | Pure Java, zero dependencies, pairs with `IOUtils`. |
| `SystemUtils` (PID, JVM, CPU, heap, local IP) | **Done** | Pure Java, zero dependencies, useful for diagnostics and health endpoints. |
| `JsonUtils` (unified `ObjectMapper`) | **Done** | Starter side. Must reuse the **same injected `ObjectMapper`** as `RedisUtils`, otherwise cached payloads can be written and read with different serialization settings. |
| `ValidationUtils` (manual validation → `BusinessException`) | **Done** | Starter side. Adds group validation and programmatic validation, and turns `ConstraintViolation` into the unified error envelope. |
| `HttpUtils` | **Done** | Decision was: JDK `java.net.http.HttpClient`, zero new dependencies. Implemented in `framework-core` with 3 s connect / 10 s request timeouts, no redirect following, no automatic retry; `sendWithRetry` is idempotent-only. No circuit breaker and no request/response masking here — those belong to a resilience library and to the starter's `LogSanitizer`. |
| `CacheService` abstraction over `RedisUtils` | **P2** | Architectural: interface boundary, whether to add Caffeine, and how it relates to `RedisUtils`. |
| `framework-test` module | **P2** | Structural: separate module or test-jar, and whether Testcontainers is an optional dependency. |
| MapStruct integration | **P2** | Needs a decision on whether to ship a sample or wire it into the scaffold template. |

### `BeanMapUtils` — measured, then fixed

While documenting the performance boundary, the reflective path was measured and turned out to be
genuinely broken rather than merely slow:

| | Before | After |
| --- | --- | --- |
| `beanToMap`, 5 properties | **131 526 ns/op** | **173 ns/op** |
| hand-written equivalent | 64 ns/op | 64 ns/op |
| ratio | **2065×** slower | **2.7×** slower |

Root cause: `Introspector.getBeanInfo` re-introspected the class on **every call**, and
`setAccessible` ran on every read. Fixed with a `ClassValue<PropertyDescriptor[]>` cache that also
opens access once per type. The measured numbers and the selection guidance are now in the javadoc.

## P2 — Low-risk enhancements

### Basic data-type operations (not started)

From the external review. Candidates:

- explicit number formatting (grouping separators, percentage, scientific-notation switch) — `BigDecimalUtils` only covers arithmetic;
- two-way business-code conversion (`code -> enum`); currently only `enum -> code` exists;
- lenient boolean/string parsing (`"1"` / `"Y"` / `"true"`).

### Reflection and bean handling

Done: `BeanMapUtils`.

Candidates:

- field-annotation scanning (collect names and values by annotation) for audit diffs and dynamic queries;
- deep property comparison for "what changed" scenarios.

Note: a `copyProperties` helper is **deliberately not planned** — see the decisions table above.

### Files and IO

Done: `FileUtils`.

Candidates:

- streaming for large files (`readBytes` loads the whole file into memory);
- CSV reading/writing for export scenarios;
- archive handling (zip upload/download).

### Observability and performance

- **Configurable `ApiLogAspect` level**: the success path is fixed at INFO and `logArgs`/`logResult` default to true, so every request pays for two full Jackson serializations plus a masking tree walk. Allow DEBUG per endpoint or add global sampling.
- **MDC propagation across thread pools**: `TraceIdFilter` only covers the servlet thread, so `traceId` is lost inside `@Async` / `CompletableFuture`. A `TaskDecorator` would fix it.
- **`LogSanitizer` double serialization**: `valueToTree` followed by `writeValueAsString` serializes twice, and `MAX_NODES` bounds traversal rather than the final string size.

### Redis wrapper

- Narrow `hGet` / `hGetAll` to `String` / `Map<String,String>` to match `StringRedisTemplate`;
- add an explicit evict-on-failure option to `getObject` / `getList` so one bad key cannot cause a permanent 500.

### Security

- `CorsConfig` only rejects the literal `"*"`; `allowed-origin-patterns: ["https://*.example.com"]` combined with `allow-credentials=true` still passes, which effectively lets any subdomain send credentials;
- `JwtService` has no `kid` / key rotation, so rotating a key forces a re-login for everyone and can cause 401 flapping during rolling deploys;
- a complete request-signing scheme (ordering, canonical string, signing, verification) on top of the existing HMAC primitives.

### Tests and documentation

- `examples/demo-app` only demonstrates logging, exceptions and pagination. The three most interesting capabilities — `RedisUtils`, `@RequestLock`, `JwtService` — have no curl-able endpoints, and the tests only assert that the beans exist;
- `docs/` and README are bilingual, so every new page must be written twice.

### Dependency governance

- `framework-spring-boot-starter` makes `spring-boot-starter-web`, `-validation`, `-aop` and `-data-redis` **mandatory** transitive dependencies, so non-web and Redis-free applications pull them in anyway. Marking them `optional` needs an impact assessment for existing consumers.

## Shipped this round

The five low-risk utilities from the external review are implemented and covered by tests:

| Class | Module | API |
| --- | --- | --- |
| `IOUtils` | core | `copy(InputStream, OutputStream)`, `copy(InputStream, OutputStream, long limit)`, `readBytes(InputStream)`, `readBytes(InputStream, int maxBytes)`, `readText(InputStream)`, `closeQuietly(Closeable)` |
| `ResourceUtils` | core | `readBytes(String classpath)`, `readText(String classpath)`, `exists(String classpath)`, `toUri(String classpath)` |
| `SystemUtils` | core | `pid()`, `javaVersion()`, `jvmName()`, `osName()`, `availableProcessors()`, `usedHeapBytes()`, `maxHeapBytes()`, `uptimeMillis()`, `localIp()` |
| `JsonUtils` | starter | `toJson(Object)`, `fromJson(String, Class<T>)`, `fromJsonToList(String, Class<T>)`, `convert(Object, Class<T>)` — backed by the injected `ObjectMapper` |
| `ValidationUtils` | starter | `validate(Object)`, `validate(Object, Class<?>... groups)`, `violations(Object)` — throws `BusinessException` carrying the formatted violations |

Both starter additions are registered in the auto-configuration as **required** collaborators
(fail fast when missing), which is deliberately the pattern the deferred P1 item wants to move to.

## Shipped recently

| Item | Where |
| --- | --- |
| Maven Wrapper | `mvnw` / `.mvn/wrapper`, pinned to Maven 3.9.9 |
| GitHub Actions matrix | JDK 17/21, `./mvnw -B clean verify` |
| Bilingual README and docs | English primary + `.zh-CN.md` |
| 406 / 413 / 503 semantics | `GlobalExceptionHandler` + `CommonErrorCode` |
| Overridable `traceIdFilter` | `@ConditionalOnMissingBean(name = "traceIdFilter")` |
| Unicode whitespace | `CharUtils` (U+3000 / U+00A0) |
| `HashUtils` binary overloads | `byte[]` overloads + unified null contract |
| `formatter` cache | `DateTimeUtils.FORMATTER_CACHE` |
| Bean / file / random strings | `BeanMapUtils` / `FileUtils` / `RandomStringUtils` |
| Declarative validation | `@InArray` / `@IdCardValid` |
| Response masking | `@Masked` + `MaskType` |
| `BeanMapUtils` performance fix | `ClassValue` cache, 2065× → 2.7× |
| HTTP client | `HttpUtils` / `HttpResult` / `HttpTransportException` + `framework.http.*` |
| `DateTimeUtils` contracts | `age` returns `int` and throws on `null`/`null`-range; `daysInclusive` throws on a reversed range; `format` validates the pattern first |
| Conditional wiring hardened | mandatory collaborators are required parameters and fail fast |
| Stream IO, classpath resources, system info | `IOUtils` / `ResourceUtils` / `SystemUtils` |
| Unified JSON entry point | `JsonUtils` (the injected `ObjectMapper`) |
| Programmatic validation | `ValidationUtils` (group support) |

## Version upgrade note

Moving to Spring Boot 4 has been assessed: only `LogSanitizer` and `RedisUtils` need Jackson 3
adaptation (package `com.fasterxml.jackson.*` → `tools.jackson.*`, exceptions become unchecked).
Everything else uses only `jakarta.*`, which 3 and 4 share. See the known-boundaries section of
[ARCHITECTURE.md](ARCHITECTURE.md).
