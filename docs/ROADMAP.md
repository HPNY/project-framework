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
  `framework-test`, `application`, `examples/demo-app`).

Current release target: the items below are for **3.1.0** (non-breaking) unless marked otherwise.

## Rejected — do not reopen without new evidence

- [x] **Do not write our own `StringUtils`** — Java 17 already has `isBlank` / `strip` / `repeat`; the
  starter uses Spring's `StringUtils` directly; `framework-core` must stay Spring-free.
- [x] **Do not write our own `CollectionUtils`** — `Collection.isEmpty()` plus the Stream API covers
  grouping, union and difference.
- [x] **Do not provide `BeanUtils.copyProperties`** — reflection is slow, fails silently on name/type
  mismatch and shallow-copies. Guidance instead: hand-written setters for few fields, MapStruct for many.
- [x] **Do not pull in Hutool-all** — its defaults conflict with this framework's security boundaries
  (no MD5, fixed-IV-free AES-GCM, strict date parsing).
- [x] **Do not publish framework artifacts** — the repository is used as a copy-first base by a single
  maintainer, so there is no `distributionManagement`, no BOM and no release pipeline. Publishing would
  create a long-lived maintenance commitment (compatibility, deprecation, mirrors) that personal use does
  not need. Revisit only if a team starts consuming the framework as an artifact.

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
  while CI runs `docker info` first and sets `-Dframework.test.redis.require-docker=true`, so a missing
  daemon fails the build instead of skipping. The module provides
  `@FrameworkRedisTest` (default image `redis:7-alpine`, override with `-Dframework.test.redis.image`,
  wired to a real Redis through `@ServiceConnection(name = "redis")`) and `JwtTestFactory` (random 32-byte secret
  `JwtProperties` / `JwtService`); `examples/demo-app` contains samples and the scaffold POM template
  includes `framework-test`. Locally without a Docker daemon the 5 Redis sample tests are skipped; CI
  forces them to run and fails when Docker is unavailable.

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
  passwords/tokens never appear (new cases in `SanitizedHttpClientTest` / `LogSanitizerTest` + auto-config
  tests). Boundary: only the injected `HttpClient` bean is covered; `HttpUtils` overloads without a
  client use the internal `defaultClient()` and bypass the wrapper. See section 11 of `docs/ARCHITECTURE.md`.

### Eight directly actionable items — completed

- [x] **Basic data-type helpers** — `BigDecimalUtils` adds `format` (grouping / scientific switch, `Locale.ROOT`, HALF_UP), `formatPercent` and grouped `percentText`; `ErrorCode` adds `fromCode` (Optional, empty for unknown/null) and `requireFromCode` (throws `IllegalArgumentException`); new `BooleanUtils.parse`/`parseBoolean` recognize `1/Y/true/yes/on/t` and `0/N/false/no/off/f`, case-insensitive and Unicode-whitespace tolerant.
- [x] **Reflection / bean tools** — new `AnnotatedFieldUtils` (annotation-driven path→value scan across nested beans, collections, maps, arrays and superclass fields; identity-based cycle/shared-reference handling, nulls kept, depth cap 32) and `BeanDiffUtils` (`Difference(path, before, after)`, root path, beans/lists/sets/maps/arrays; type mismatch and null/non-null become differences instead of exceptions; cycles deduplicated by object pair).
- [x] **Files and IO** — `FileUtils` adds streaming `copy` overloads and `forEachLine`; new `CsvUtils` (UTF-8, CRLF, quotes / embedded commas / multi-line fields / doubled-quote round-trip, streaming read, unclosed quote throws `IOException`); new `ZipUtils` (directory zip and streaming unzip rejecting absolute paths and Zip Slip).
- [x] **Observability and performance** — `@ApiLog` adds `level` (TRACE/DEBUG/INFO/WARN; sanitization is skipped when the level is off); new `MdcTaskDecorator` auto-registered, with a demo-app `@Async` integration test proving `traceId` survives; `LogSanitizer.sanitize` now uses single-pass `SanitizingJsonGenerator` streaming masking + `LimitedWriter` capping the final output by character count.
- [x] **Redis wrapper polish** — `hGet` returns `String`, `hGetAll` returns `Map<String,String>`; `getObject`/`getList` gain `deleteOnFailure` overloads that delete a corrupt key, log a warning and return `null`; the default still throws. Tests cover dirty-data eviction.
- [x] **Security follow-ups** — `CorsConfig` rejects any origin pattern containing `*` when `allow-credentials=true` (including wildcard subdomains); `JwtProperties` adds `kid` and `previous-keys`, `JwtService` signs with the active kid, verifies strictly by kid and still accepts legacy tokens without kid, keeping old tokens valid during rotation; new `RequestSignUtils` (sorted params + URL-encoded canonical string + HMAC-SHA256 + constant-time verify) with round-trip tests.
- [x] **Example and documentation** — `examples/demo-app` adds `RedisDemoController` (`POST/GET /api/demo/redis`, `POST /api/demo/lock`) and the conditionally enabled `JwtDemoController` (`POST /api/demo/jwt/token`, `GET /api/demo/jwt/verify`), plus `@FrameworkRedisTest` integration tests for Redis/Lock and a JWT endpoint test; README (zh/en) documents curl examples and all bilingual docs were synced.
- [x] **Dependency governance** — starter's `spring-boot-starter-web`, `-validation`, `-aop` and `-data-redis` are `optional`; auto-configuration is split into 8 classpath-conditional classes; `examples/demo-app` and the scaffold template declare all four starters; `NonWebAutoConfigurationTest` hides Web/Validation/AOP/Redis with `FilteredClassLoader` and proves a non-web context starts; impact notes live in section 12 of `docs/ARCHITECTURE.md` (a dependency-level compatibility change for 3.1.0 release notes).

### Residual-risk hardening — completed

- [x] **Log security** — `@ApiLog` now logs method arguments as a named object; `LogSanitizer.sanitizeArguments(names, args)` masks `token`/`password` by parameter name. `sanitizeText` masks compact JWTs, Bearer tokens, PEM private keys and sensitive `key=value` fragments across every string leaf, JSON text node, form/query value and error summary; HTTP failure messages are sanitized before logging and serialization failure never falls back to `toString()`.
- [x] **Redis CI gate** — `DockerAvailableCondition` supports `framework.test.redis.require-docker`; when enabled and Docker is absent, Redis tests fail instead of being skipped. The CI workflow runs `docker info` and forces the flag.
- [x] **Zip hardening** — `ZipUtils.ZipLimits` defaults to 10,000 entries / 100 MiB per entry / 1 GiB total with an overload to override; streaming counting, temporary-file replacement, invalid-path conversion to `IOException`, rejection of existing symlinks, and `zipDirectory` symlink/self-archive skipping.
- [x] **Canonical request-lock keys** — v2 canonical length-prefixed encoding (sorted Map/Set and fields, ordered List/array) hashed with SHA-256; raw parameter values are no longer written to Redis, default `toString()` identity is not used, and `delimiter` is compatibility-only.
- [x] **Structural diff and coverage gates** — `BeanDiffUtils` compares Map/Collection implementations structurally while keeping array type checks; starter/core coverage raised by direct generator, HTTP delegation and pure-system tests; CI enforces JaCoCo line/branch thresholds with `scripts/verify-coverage.sh`.

### Log troubleshooting — completed

- [x] **Controlled raw-value debugging** — `framework.logging.api.debug-raw-keys` is resolved by `DebugRawKeysPolicy` only under the `dev`/`local` profile and ignored with a startup warning elsewhere; when active it unmasks only exact-matching String/CharSequence/Character argument/result fields (containers, arrays, binary data, multipart files and summaries stay masked), and both activation and rejection log a WARN.
- [x] **Safe JWT diagnostics** — `JwtService` emits a single DEBUG line `jwt_validation_failed reason=<expired|malformed|bad-signature|unsupported|missing-claim|invalid|missing-token> kid=<sanitized|-> fingerprint=<12 hex>`; the fingerprint is `SHA-256(token)` truncated to 12 hex characters, `kid` is read from the token header, sanitized and capped at 64 characters, and neither the token, its claims nor exception messages are logged. `@ApiLog` error summaries additionally append the direct cause's simple class name without its message.

### Base-framework enablement — completed

- [x] **Application skeleton** — new `application` module (`project-application`): layered sample (`web` / `service` / `repository` / `model` / `mapper`), in-memory repository, multi-profile configuration (`application.yml` / `-dev` / `-prod`), unified response, access logging, traceId and a system-info endpoint; 17 tests, runs with `java -jar application/target/project-application-3.0.0.jar`.
- [x] **Centralized build rules** — the root POM now owns `annotationProcessorPaths` (lombok → lombok-mapstruct-binding → mapstruct-processor → spring-boot-configuration-processor), enforces JDK 17+/Maven 3.9+ with `maven-enforcer-plugin`, manages `project-application`, and registers the module in the reactor.
- [x] **In-repo module scaffolder** — `scripts/new-module.ps1` generates an in-repo business module under `modules/`, computes the parent `relativePath` from the directory depth, registers the module in the root POM (idempotent, transactional with rollback), supports `-WhatIf` and `-RegisterModule:$false`; a generated module compiles against the parent conventions without extra configuration.
- [x] **Extension guide** — `docs/DEVELOPMENT.md` / `DEVELOPMENT.zh-CN.md` cover module roles, the three extension paths, layering, configuration hierarchy, business auto-configuration, dependency rules, coverage gates and a review checklist.
- [x] **Application coverage gate** — `scripts/verify-coverage.sh` now reports and gates `application` (85% line / 60% branch) alongside core/starter and the aggregate.
- [x] **Runtime infrastructure** — `application` depends on `spring-boot-starter-actuator` with build-info; only `health` and `info` are exposed (`show-details=never`, `env`/`beans`/`configprops`/`mappings` stay 404), liveness/readiness probe groups are enabled, and `info` merges `app`/`build`/`java`. An opt-in `openapi` Maven profile adds springdoc (`/v3/api-docs`, `/swagger-ui/index.html`) without widening the default dependency surface. `ActuatorEndpointTest` pins all of it.
- [x] **Copy-first workflow documented** — `docs/DEVELOPMENT.md` section 9 (中文同名章节) records what a project copy keeps/deletes, the rename checklist, and how the base and a copy stay apart; the guides state that publishing is optional and currently out of scope.

## Version notes

- **3.0.0** (released) contains the breaking `DateTimeUtils` contract change and the fail-fast
  auto-configuration; everything in "Completed" except "Cache abstraction", "Test support",
  "Mapping and Lombok", "Outbound HTTP masking", the "Eight directly actionable items" and
  "Residual-risk hardening", "Log troubleshooting" and "Base-framework enablement" belongs to it.
- **3.1.0** (planned) carries every entry completed after 3.0.0 (cache abstraction, test support,
  MapStruct + Lombok, outbound HTTP masking, the eight directly actionable items, residual-risk hardening, log troubleshooting and base-framework enablement); list these as
  migration/compatibility notes in the release notes: dependency governance (Web/Validation/AOP/Redis
  starters become optional in the starter) and the narrowed `RedisUtils.hGet`/`hGetAll` return types
  (`String` / `Map<String,String>`), the `@ApiLog` argument log changing from array to named object, new
  default `ZipUtils.unzip` limits, and the `v2` request-lock key format (old/new instances do not share
  locks during a rolling deploy; `delimiter` is ignored), plus the new `framework.logging.api.debug-raw-keys`
  (empty by default, effective only under `dev`/`local`) and the `@ApiLog` error summary carrying the cause class name.
  The new `application` module and `modules/*` business modules are additive (no existing API change); the
  root POM now configures annotation processors centrally, so a module that previously declared its own
  `annotationProcessorPaths` keeps its own list (child wins, parent list is not appended).
- Moving to Spring Boot 4 stays a separate decision: only `LogSanitizer` and `RedisUtils` need Jackson 3
  adaptation; everything else uses `jakarta.*`, shared by 3 and 4.
