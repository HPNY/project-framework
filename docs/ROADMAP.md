# Roadmap — cross-session task list

[English](ROADMAP.md) | [简体中文](ROADMAP.zh-CN.md)

> **This file is the task list for this repository and is meant to be read at the start of every
> new session.** Items carry a checkbox and a "done means" note so work can be resumed without
> re-deriving context.

## How to read it

- `- [ ]` open, `- [x]` done. Do not check an item off without a build plus a test that proves it.
- **需决策 / Decision needed** — the blocker is a product/design choice, not code. Ask before building.
- **Rejected** — a decision was already made; do not reopen without new evidence.
- Test counts in README must stay in sync with reality (`framework-core`, `framework-spring-boot-starter`,
  `examples/demo-app`).

Current release target: the items below are for **3.1.0** (non-breaking) unless marked otherwise.

## Ready to implement (no decision needed)

- [ ] **Basic data-type helpers**
  - number formatting (grouping separators, percentage, scientific-notation switch) — `BigDecimalUtils`
    only does arithmetic today;
  - two-way business-code conversion (`code -> enum`); only `enum -> code` exists;
  - lenient boolean/string parsing (`"1"` / `"Y"` / `"true"`).
  - Done means: helpers exist with boundary tests, and `code -> enum` covers the unknown-code case
    explicitly.

- [ ] **Reflection / bean utilities beyond `BeanMapUtils`**
  - field-annotation scanning (collect name + value by annotation) for audit diffs and dynamic queries;
  - deep property comparison for "what changed" reports.
  - Done means: both work on nested beans and have negative tests (cycles, nulls, type mismatch).
  - Note: a `copyProperties` helper stays **rejected** — see below.

- [ ] **Files and IO beyond `FileUtils`**
  - streaming for large files (`readBytes` loads everything into memory today);
  - CSV read/write for export scenarios;
  - archive handling (zip upload/download).
  - Done means: streaming path is used by `FileUtils` for large files, and CSV round-trips quotes,
    embedded commas and CRLF.

- [ ] **Observability and performance**
  - make the `ApiLogAspect` success level configurable (today fixed at INFO while `logArgs`/`logResult`
    default to true, so every request pays two full Jackson serializations);
  - propagate MDC across thread pools (`TaskDecorator`) so `@Async` keeps `traceId`;
  - remove the double serialization in `LogSanitizer` (`valueToTree` then `writeValueAsString`) and cap
    the final string size, not just the node count.
  - Done means: the log level can be set per endpoint, an async test asserts `traceId` survives, and
    the sanitizer no longer serializes twice.

- [ ] **Redis wrapper polish**
  - narrow `hGet` / `hGetAll` from `Object` / `Map<Object,Object>` to `String` / `Map<String,String>`;
  - add an explicit evict-on-failure option to `getObject` / `getList` so one bad key cannot cause a
    permanent 500.
  - Done means: signatures match `StringRedisTemplate`, and a test proves a corrupt value is evicted
    and `null` is returned when the option is on.

- [ ] **Security follow-ups**
  - `CorsConfig` only rejects the literal `"*"`; also reject wildcard patterns combined with
    `allow-credentials=true`;
  - `JwtService` has no `kid` / key rotation — design and implement smooth rotation;
  - a complete request-signing flow (ordering, canonical string, sign, verify) on top of `HashUtils`.
  - Done means: a test proves a wildcard subdomain + credentials combination is rejected at startup;
    rotation keeps old tokens valid during a rolling deploy; signing has a round-trip test.

- [ ] **Example and documentation**
  - add curl-able endpoints to `examples/demo-app` for `RedisUtils`, `@RequestLock` and `JwtService`
    (today only logging, exceptions and pagination are demonstrated);
  - keep the bilingual docs in sync whenever a new page is added.
  - Done means: the three capabilities have endpoints and integration tests, and README documents them.

- [ ] **Dependency governance**
  - `framework-spring-boot-starter` forces `spring-boot-starter-web`, `-validation`, `-aop` and
    `-data-redis` on every consumer. Assess the impact, then mark the optional ones `optional`.
  - Done means: an impact note listing what changes for consumers, the dependencies marked optional,
    and a consumer-side test proving a non-web app starts without them.

## Rejected — do not reopen without new evidence

- [x] **Do not write our own `StringUtils`** — Java 17 already has `isBlank` / `strip` / `repeat`; the
  starter uses Spring's `StringUtils` directly; `framework-core` must stay Spring-free.
- [x] **Do not write our own `CollectionUtils`** — `Collection.isEmpty()` plus the Stream API covers
  grouping, union and difference.
- [x] **Do not provide `BeanUtils.copyProperties`** — reflection is slow, fails silently on name/type
  mismatch and shallow-copies. Guidance instead: hand-written setters for few fields, MapStruct for many.
- [x] **Do not pull in Hutool-all** — its defaults conflict with this framework's security boundaries
  (no MD5, fixed-IV-free AES-GCM, strict date parsing).

## Completed

### P1 — completed

- [x] **`DateTimeUtils` contracts unified on throwing with specific messages** — `age` returns `int`
  and throws on `null` / reversed range; `daysInclusive` throws on `end < start`; `format` validates
  the pattern before checking the date. `parseDate` / `parseDateTime` still return `null` for blank
  input by design.
- [x] **`@ConditionalOnBean` chain hardened** — `LogSanitizer` and `ApiLogAspect` take mandatory
  collaborators as required parameters and fail fast; `RedisUtils` / `RequestLockAspect` keep their
  condition because Redis is genuinely optional.

### Utilities — completed

- [x] Bean / map conversion: `BeanMapUtils` (including a performance fix: 131 526 → 173 ns/op, 2065× → 2.7×)
- [x] File IO and Base64: `FileUtils`
- [x] Stream IO, classpath resources, system info: `IOUtils` / `ResourceUtils` / `SystemUtils`
- [x] Unified JSON entry point: `JsonUtils`
- [x] Programmatic validation with groups: `ValidationUtils`
- [x] HTTP client: `HttpUtils` / `HttpResult` / `HttpTransportException` + `framework.http.*`
- [x] Declarative validation: `@InArray` / `@IdCardValid`
- [x] Response masking: `@Masked` + `MaskType`
- [x] Unicode whitespace: `CharUtils` (U+3000 / U+00A0)
- [x] Binary digest overloads and unified null contract: `HashUtils`
- [x] Formatter cache: `DateTimeUtils.FORMATTER_CACHE`

### Engineering — completed

- [x] Maven Wrapper (`mvnw`, `only-script`, Maven 3.9.9)
- [x] GitHub Actions matrix (JDK 17/21) running `./mvnw -B -ntp clean verify`
- [x] Bilingual docs: README, ARCHITECTURE, SECURITY, ROADMAP (English primary + `.zh-CN.md`)
- [x] 406 / 413 / 503 semantics in `GlobalExceptionHandler` + new error codes
- [x] Overridable `traceIdFilter` via `@ConditionalOnMissingBean(name = "traceIdFilter")`
- [x] Dependency upgrades: Spring Boot 3.5.16 / Java 17, `bcprov-jdk18on` 1.78.1 (`optional`)

### Cache abstraction — completed

- [x] **`CacheService` abstraction over `RedisUtils`** — the interface keeps only `get` / `put` / `evict`
  / `getOrLoad`; the interface lives in `framework-core` (plain Java) and `RedisCacheService` in the
  starter. No Caffeine / second-level cache was added (a custom `CacheService` bean is the extension
  path). `RedisUtils` stays public as the low-level entry point for Hash/List/Set/ZSet and
  `getTemplate()`; business object caching prefers `CacheService`. `getOrLoad`'s load-once guarantee is
  single-flight within one JVM; corrupt JSON is deleted and reloaded as a miss. Tests cover TTL forwarding,
  load-once under concurrency, no caching of null or failures, corrupt-JSON self-healing, and
  auto-configuration conditions plus override.

### Test support — completed

- [x] **`framework-test` module** — implemented as a standalone Maven module rather than a `test-jar` on
  the starter: a test-jar would export all of the starter's internal test classes as API, and its test-scope
  dependencies do not propagate (JUnit / Spring Boot Test / Testcontainers would have to be added and
  version-aligned by each consumer). The standalone module is consumed with `test` scope, brings its
  dependencies along and never reaches production artifacts. Testcontainers is a regular (not `optional`)
  dependency so `@FrameworkRedisTest` works out of the box; tests are skipped when no Docker is detected,
  and CI's `ubuntu-latest` has Docker so they actually run there. The module provides
  `@FrameworkRedisTest` (default image `redis:7-alpine`, override with `-Dframework.test.redis.image`,
  wired to a real Redis through `@ServiceConnection`) and `JwtTestFactory` (random 32-byte secret
  `JwtProperties` / `JwtService`); `examples/demo-app` contains samples and the scaffold POM template
  includes `framework-test`. The local commit had no Docker available, so the 2 Redis sample tests were
  skipped; the other tests and configuration-registration tests pass.

### Mapping and Lombok — completed

- [x] **MapStruct integration** — wired into the scaffold POM template `scripts/templates/pom.xml.tpl`
  (with sample and test in `examples/demo-app`), no separate sample module. MapStruct is pinned to
  `1.6.3` (the just-released `1.7.0` already shows regressions, so upgrades wait); Lombok uses the
  Spring Boot BOM-managed `1.18.46`; `lombok-mapstruct-binding` `0.2.0`. `mapstruct` is a regular compile
  dependency, `lombok` is `optional` and excluded from the executable jar by `spring-boot-maven-plugin`,
  and `mapstruct-processor` lives only in `annotationProcessorPaths` in the order lombok →
  lombok-mapstruct-binding → mapstruct-processor. Samples: `EchoView` (Lombok), `EchoMapper`
  (`@Mapper(componentModel = "spring")`) and `EchoMapperIntegrationTest`. A freshly generated project was
  verified to compile and test with no extra steps; see section 10 of `docs/ARCHITECTURE.md`.

### Outbound HTTP masking — completed

- [x] **HTTP request/response masking** — implemented as a bean wrapping the JDK `HttpClient`:
  `SanitizedHttpClient` is registered as the `HttpClient` bean when `framework.http.logging.enabled=true`
  (off by default; a user-defined bean still wins), reusing the starter's `LogSanitizer` (new
  `sanitizeJson` / `sanitizeForm` / `sanitizeQuery`). Only JSON and `x-www-form-urlencoded` bodies are
  recorded; bodies over `max-body-length` are skipped entirely; headers are not logged by default and
  sensitive headers are replaced with `***`. Both `send` and `sendAsync` are covered, and logging
  failures never affect calls. Local HttpServer + Logback captured-log tests prove that raw
  passwords/tokens never appear (11 `SanitizedHttpClientTest` + 2 `LogSanitizerTest` + 2 auto-config
  tests). Boundary: only the injected `HttpClient` bean is covered; `HttpUtils` overloads without a
  client use the internal `defaultClient()` and bypass the wrapper. See section 11 of `docs/ARCHITECTURE.md`.

## Version notes

- **3.0.0** (released) contains the breaking `DateTimeUtils` contract change and the fail-fast
  auto-configuration; everything in "Completed" except "Cache abstraction", "Test support" and
  "Mapping and Lombok", "Outbound HTTP masking" belongs to it.
- **3.1.0** (planned) is for the open non-breaking items above plus the completed "Cache abstraction",
  "Test support", "Mapping and Lombok" and "Outbound HTTP masking" entries (merged after 3.0.0).
- Moving to Spring Boot 4 stays a separate decision: only `LogSanitizer` and `RedisUtils` need Jackson 3
  adaptation; everything else uses `jakarta.*`, shared by 3 and 4.
