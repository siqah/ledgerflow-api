# Security in LedgerFlow

This document explains the security controls currently implemented in LedgerFlow, and the important gaps to know about.

---

## 1. Security goals

LedgerFlow handles wallet balances and money transfers, so the API needs to protect:

- **Accounts** (only the real user can log in)
- **Passwords** (never stored in plain text)
- **Wallet access** (users can only act on their own wallet)
- **Money movement** (no duplicate or unauthorized transfers)
- **Error responses** (clear but not leaking internal stack traces)

---

## 2. Authentication model (JWT, stateless)

LedgerFlow uses **stateless JWT bearer authentication**.

### What “stateless” means
The server does not keep a login session in memory.
Every protected request must send:

```http
Authorization: Bearer <jwt-token>
```

The token is validated on each request.

---

## 3. Registration and password security

### Registration
`POST /api/auth/register`
- validates input (`@Valid`)
- normalizes email (trim + lowercase)
- rejects duplicate emails
- hashes password with BCrypt
- stores only `password_hash`

### Login
`POST /api/auth/login`
- loads user by email
- verifies password with `PasswordEncoder.matches(...)`
- returns JWT on success
- returns `401 Unauthorized` on invalid credentials

### Password hashing
Configured in `SecurityConfig`:

```java
@Bean
public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
}
```

BCrypt is a one-way password hashing algorithm (with salt). The raw password is not stored.

---

## 4. JWT generation and validation

`JwtService` (`src/main/java/com/ledgerflow/api/security/JwtService.java`) handles tokens.

### Token contains
- `sub` (subject): user ID
- `email`: user email claim
- `iat`: issued at
- `exp`: expiration
- signature (HMAC-SHA)

### Token validation
On protected requests, the filter:
1. extracts the `Bearer` token
2. parses/verifies signature
3. checks expiration
4. reads user ID from `sub`
5. loads user from DB
6. sets Spring Security authentication

If invalid/expired/missing: request is not authenticated.

### JWT config
`application.yml`:
- `app.jwt.secret` (default dev value, override with `APP_JWT_SECRET`)
- `app.jwt.expiration-minutes`

**Important:** the default secret is for local development only. Use a long random secret in production.

---

## 5. Request authorization (Spring Security)

`SecurityConfig` defines security rules.

### Public endpoints
- `/api/auth/**`
- `/v3/api-docs/**`
- `/swagger-ui/**`
- `/swagger-ui.html`

### Protected endpoints
Everything else requires authentication.

Examples:
- `GET /api/wallets/me`
- `GET /api/wallets/transactions`
- `POST /api/transfers`

### Stateless session policy
```java
sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
```

### CSRF disabled
CSRF is disabled because this is a stateless JWT API (no cookie session auth).

---

## 6. How a protected request is processed

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant F as JwtAuthenticationFilter
    participant J as JwtService
    participant DB as DB/UserRepository
    participant S as Spring Security
    participant API as Controller

    C->>F: Request + Authorization: Bearer <token>
    F->>J: extractUserId(token)
    J-->>F: userId (if valid)
    F->>DB: find user by id
    DB-->>F: user
    F->>S: set Authentication (AuthenticatedUser)
    S->>API: allow request
    API-->>C: response
```

If validation fails, Spring Security returns `401` (or `403` for forbidden access cases) as `ProblemDetail`.

---

## 7. Authorization at business level (wallet ownership)

Authentication answers: “Who are you?”
Authorization/business checks also answer: “Is this your resource?”

Example in transfer flow:
- sender wallet is loaded by authenticated `userId`
- transfer debits the authenticated user’s wallet (not an arbitrary sender wallet from request body)

This prevents a user from sending money from someone else’s wallet by passing another ID.

---

## 8. Transfer safety controls (security-critical)

The transfer endpoint has extra protections because it moves money.

### Required idempotency key
`POST /api/transfers` requires:
```http
Idempotency-Key: <unique-key>
```

This prevents duplicate transfers when clients retry.

### Idempotency conflict protection
- same key + same payload => returns original result
- same key + different payload => `409 Conflict`
- same key in progress => `409 Conflict`

### DB-enforced uniqueness
`idempotency_keys` has a unique constraint on `(user_id, idem_key)`.

### Pessimistic locking
Wallet rows are locked with `PESSIMISTIC_WRITE` during transfer to prevent race conditions/double spending.

### Transactional atomicity
`TransferService.transfer(...)` is `@Transactional`, so partial money movement is rolled back on failure.

---

## 9. Input validation and error handling

### Validation
DTOs use Jakarta Validation annotations (`@NotBlank`, `@Email`, `@NotNull`, `@Positive`, `@Digits`, etc.).
Invalid input returns `400` with `ProblemDetail`.

### Safe error format
`GlobalExceptionHandler` returns RFC 7807 `ProblemDetail` responses.

Benefits:
- consistent error structure
- no stack trace leakage in normal error responses
- clear status/title/detail

The security config also returns `ProblemDetail` for:
- `401 Unauthorized` (missing/invalid auth)
- `403 Forbidden`

---

## 10. Database-level protections

Security/safety is not only in Java code; the DB enforces rules too:

- unique user email
- one wallet per user (`wallets.user_id` unique)
- unique idempotency key per user (`user_id`, `idem_key`)
- foreign keys between users/wallets/transfers/ledger entries
- check constraints (e.g. non-negative balance, positive transfer amount, ledger type)
- money stored as `NUMERIC(19,4)`

This protects data integrity even under concurrency.

---

## 11. Hardening that is in place

- **CORS allowlist.** `app.cors.allowed-origins`, overridden by `APP_CORS_ALLOWED_ORIGINS`. Credentials are not allowed; the browser sends the JWT in `Authorization`.
- **Rate limits.** In-memory token buckets on `/api/auth/**` and `/api/transfers/**`. Excess requests get `429` `ProblemDetail` and `Retry-After`. This is per process, not a global lockout.
- **Correlation ids.** Every response carries `X-Request-Id` (generated, or echoed when the inbound value is a short safe token). The same id is in the log pattern.
- **Actuator.** Only `health`, `info`, and `metrics` are exposed. Health and info are public; health details stay hidden from anonymous callers. Metrics require a JWT. `env`, `configprops`, `heapdump`, and `shutdown` are disabled.
- **JWT secret.** `APP_JWT_SECRET` overrides the dev default. The default is not a production secret.

## 12. Current security gaps (important)

These are not implemented yet:

- Refresh tokens / logout / token revocation
- Account lockout beyond the in-memory auth rate limit
- MFA/2FA
- Role-based admin access
- Audit logs / security event monitoring
- Secret rotation / external secret manager
- Distributed rate limiting across multiple API instances
- Browser security headers (CSP, HSTS) on the web tier

See `MISSING_FEATURES.md` for the full list.

---

## 13. Production checklist (minimum)

Before real production use:
- Set a strong `APP_JWT_SECRET` (long random value, at least 32 bytes, not the default)
- Set `APP_CORS_ALLOWED_ORIGINS` to the real frontend origin
- Use HTTPS only
- Use real DB credentials/secrets via environment/secret manager
- Put the API behind a proxy that sets `X-Forwarded-For` only if `APP_RATE_LIMIT_TRUST_FORWARDED=true`
- Add monitoring/alerting and audit logs on top of Actuator
- Add token refresh/revocation
- Add a distributed rate limiter if you run more than one instance
