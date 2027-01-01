# Security notes

[English](SECURITY.md) | [简体中文](SECURITY.zh-CN.md)

This document records the security measures built into the framework, its secure defaults, and the responsibilities that **consumers must take on themselves**.

> The measures below come from static design and code review; no dynamic penetration testing was performed. Before a business system goes live, its owner should confirm and remediate the remaining risks.

## 1. Security measures built into the framework

| Risk | How the framework handles it |
| --- | --- |
| Hard-coded keys | The framework source contains **no keys**. JWT is disabled by default; enabling it requires a Base64 random secret from an environment variable or a key-management system, and startup fails if it is missing or too short |
| Insufficient JWT validation | Fixed HS256 algorithm allow-list, enforced `iss` / `aud`, required checks on `exp` / `iat` / `jti` / `sub`, a 300-second clock-skew ceiling, and a uniform 401 on failure |
| Insecure symmetric encryption | `AesGcmUtils` uses AES-GCM with a fresh random 12-byte IV per encryption and a 128-bit auth tag; the key is injected entirely by the caller |
| MD5 and fast digests | No MD5. Provides SHA-256 / SHA-512 / HMAC-SHA256 / SM3 digest primitives plus constant-time comparison |
| Password storage | **No password hashing is provided**, and fast digests must not be used for passwords. Use a salted slow hash such as Argon2id / scrypt / PBKDF2 / BCrypt |
| Tokens leaking into logs | Access logging is triggered explicitly by `@ApiLog` and never reads or records headers. Arguments are logged by parameter name and masked by field name; every string value, form/query value, JSON text node and error summary is also masked for compact JWTs, Bearer tokens, PEM private keys and sensitive `key=value` fragments. This is a safety net, not a guarantee against arbitrary custom token formats or encoded secrets — use `@ApiLog(args=false)` where needed |
| Debug values bypassing masking | `framework.logging.api.debug-raw-keys` is honoured **only** under the `dev`/`local` profile; on any other profile it is ignored and warned about, and every activation logs a startup warning. Even when active it only unmasks exact-matching String/CharSequence/Character fields — containers, arrays, binary data, multipart files and summaries stay masked. Never enable it in production: the raw value bypasses content masking entirely |
| Binary/file log bloat or leakage | Nested `byte[]` is recorded as length only; `MultipartFile` as filename and size only; streams and servlet objects are never expanded |
| Stack-trace leakage | Global exception handling writes structured logs; clients receive only a generic message and a stable error code |
| CORS allowing any origin by default | Off by default; when enabled, origins must be configured explicitly, and wildcard origins are rejected together with credentials |
| TraceId log injection | Only request IDs matching an 8–64 character allow-list are accepted; anything else is regenerated. MDC is restored after the request |
| ID/passport masking failing silently | `mask` accepts only valid document numbers, throws without echoing the input; `MaskingUtils` masks every hidden character and the whole value when head+tail covers it, and never leaks non-asterisk characters from masked positions |

## 2. What consumers must handle themselves

### 2.1 Keys and configuration

- `framework.jwt.enabled` defaults to `false`, which only means "not enabled" — **it does not mean your endpoints are protected**. If you expose business endpoints, you must add an authentication/authorisation filter.
- Read keys from environment variables, a key-management system or a configuration service. Never commit them in plaintext in `application.yml`.
- Do not disable TLS certificate validation.
- Rotate keys when the framework is upgraded or a key may have leaked. See the JWT design section in [ARCHITECTURE.md](ARCHITECTURE.md).

### 2.2 Authentication and authorisation

- `JwtService` only issues and validates tokens. It **does not include** login, refresh tokens, a revocation list or permission checks. For "logout means invalid", maintain a `jti` blacklist in Redis and enforce it in a unified filter or Spring Security.
- Do not put an organisation or tenant identifier into `iss`. Carry it as a separate business claim and validate it on your side.
- Set upload size limits, timeouts and rate limits on every public endpoint.

### 2.3 Business-side responsibilities

- Log masking is a safety net based on **parameter/field names and high-confidence content shapes**, not a data-classification system. Encoded values, custom token formats, unknown field names and full document numbers in ordinary fields can still slip through; add new sensitive keys to `extra-sensitive-keys`, avoid logging raw business payloads, or use `@ApiLog(args=false)`.
- `@RequestLock` only prevents rapid duplicate submissions and **does not guarantee cross-request idempotency**. Critical operations still need a unique database constraint or an idempotency table.
- Local validation can never prove authenticity: `IdCardUtils` / `PassportUtils` only check format and structure. Real identity verification must call a third-party identity-verification service.
- Troubleshooting is designed to work without raw tokens: failed JWT validation logs a `reason`, a sanitized `kid` and a 12-hex-character `SHA-256` fingerprint, which is enough to correlate a client token with server-side events. Do not switch on `debug-raw-keys` in a shared or production environment to obtain the raw token.

## 3. Secure defaults at a glance

| Setting | Default | Security meaning |
| --- | --- | --- |
| `framework.jwt.enabled` | `false` | `JwtService` is not registered; enabling requires a strong secret |
| `framework.web.cors.enabled` | `false` | Cross-origin requests are not allowed |
| `framework.logging.trace-id.enabled` | `true` | Request IDs are generated/propagated and MDC is cleaned up |
| `framework.logging.api.enabled` | `true` | Applies only to `@ApiLog`; unannotated endpoints are untouched |
| `framework.logging.api.log-args` | `true` | Arguments are logged (masked); disable explicitly on sensitive endpoints |
| `framework.logging.api.log-result` | `true` | Results are logged (masked); disable explicitly on sensitive endpoints |
| `framework.logging.api.max-payload-length` | `2048` | Caps the size of a single log payload |
| `framework.logging.api.debug-raw-keys` | `[]` | Local-debug allowlist, effective only under `dev`/`local`; unmasks exact-matching String fields and is ignored elsewhere |
| Actuator endpoints | `health` + `info` only | `show-details=never`; `env`/`beans`/`configprops`/`mappings` are not exposed, so connection strings, environment variables and bean graphs stay internal |
| `framework.jwt.clock-skew` | `30s` | Clock-drift tolerance across nodes, capped at 300 seconds |
