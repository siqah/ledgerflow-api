# IoC and DI in LedgerFlow (Beginner Guide)

This guide explains **IoC (Inversion of Control)** and **DI (Dependency Injection)** using the actual LedgerFlow codebase.

If these terms feel confusing: that’s normal. The idea is simple once you see it in real code.

---

## 1. The simple idea

### Without IoC/DI (you create everything yourself)

Imagine `TransferController` creating its own service, and the service creating its own repositories, DB connections, JWT tools, etc.

That would look like:

```java
public class TransferController {
    private final TransferService transferService = new TransferService(...lots of objects...);
}
```

Problems:
- Hard to test (you can’t easily replace real DB/repositories with mocks)
- Hard to change (every class is tightly glued to concrete classes)
- Messy object creation everywhere

### With IoC/DI (Spring creates and gives objects)

You declare what you need, and Spring provides it:

```java
@RestController
public class TransferController {
    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService; // Spring gives this
    }
}
```

You did **not** write `new TransferService(...)`.  
Spring did.

---

## 2. What IoC means

**IoC = Inversion of Control**

“Control” means: *who controls object creation and wiring?*

- **Normal control:** your code creates objects (`new ...`) and connects them.
- **Inverted control:** a framework (Spring) creates objects and connects them.

In LedgerFlow, Spring Boot is the IoC container.

When the app starts (`LedgerFlowApiApplication`), Spring:
1. Scans the project for classes/components
2. Creates objects (beans)
3. Connects dependencies between them
4. Manages their lifecycle

Entry point:

`src/main/java/com/ledgerflow/api/LedgerFlowApiApplication.java`

```java
@SpringBootApplication
public class LedgerFlowApiApplication {
    public static void main(String[] args) {
        SpringApplication.run(LedgerFlowApiApplication.class, args);
    }
}
```

`@SpringBootApplication` tells Spring to start the container and scan components.

---

## 3. What DI means

**DI = Dependency Injection**

A “dependency” is something a class needs to do its job.

Example:
- `TransferController` needs `TransferService`
- `TransferService` needs repositories
- `JwtAuthenticationFilter` needs `JwtService`

Instead of creating dependencies inside the class, they are **injected** (passed in), usually through the constructor.

This is DI:

```java
public TransferController(TransferService transferService) {
    this.transferService = transferService;
}
```

`transferService` is the dependency. Spring injects it.

---

## 4. Real example #1: Controller -> Service

### `TransferController`
`src/main/java/com/ledgerflow/api/transfer/TransferController.java`

```java
@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }
}
```

What is happening:
- `@RestController` tells Spring: “manage this class as a web controller bean”.
- Spring sees the constructor needs a `TransferService`.
- Spring finds/creates a `TransferService` bean and injects it.

The controller only handles HTTP concerns. It delegates business logic to the service.

---

## 5. Real example #2: Service -> Repositories + EntityManager

### `TransferService`
`src/main/java/com/ledgerflow/api/transfer/TransferService.java`

```java
@Service
public class TransferService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final TransferRepository transferRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final EntityManager entityManager;

    public TransferService(UserRepository userRepository,
                           WalletRepository walletRepository,
                           TransferRepository transferRepository,
                           LedgerEntryRepository ledgerEntryRepository,
                           IdempotencyKeyRepository idempotencyKeyRepository,
                           EntityManager entityManager) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transferRepository = transferRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.entityManager = entityManager;
    }
}
```

What is happening:
- `@Service` marks this as a Spring-managed business-logic bean.
- Spring injects repository beans and JPA `EntityManager`.
- `TransferService` can focus on transfer rules (idempotency, locking, double-entry ledger).

This is a big benefit: the transfer logic does not create DB access objects manually.

---

## 6. Real example #3: Auth service dependencies

### `AuthService`
`src/main/java/com/ledgerflow/api/auth/AuthService.java`

```java
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }
}
```

Notice `PasswordEncoder` is injected as an interface/type.  
The actual bean is created in `SecurityConfig`:

`src/main/java/com/ledgerflow/api/security/SecurityConfig.java`

```java
@Bean
public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
}
```

This means:
- `AuthService` depends on “a password encoder”
- Spring injects the BCrypt implementation
- You could swap implementation later with minimal code changes

---

## 7. Real example #4: Security config (IoC + DI together)

### `SecurityConfig`
`src/main/java/com/ledgerflow/api/security/SecurityConfig.java`

```java
@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        ...
        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
```

What is happening:
- `@Configuration` means this class provides bean definitions.
- `jwtAuthenticationFilter` is injected into `SecurityConfig`.
- `securityFilterChain(...)` is a `@Bean` method: Spring calls it and manages the returned object.
- `PasswordEncoder` is also defined as a bean in this class.

So Spring wires the security pieces together.

---

## 8. Real example #5: Filter uses injected service

### `JwtAuthenticationFilter`
`src/main/java/com/ledgerflow/api/security/JwtAuthenticationFilter.java`

```java
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }
}
```

- `@Component` = Spring-managed bean.
- `JwtService` is injected.
- The filter does not create `JwtService` itself.

Also, `JwtService` is a `@Service` bean:

`src/main/java/com/ledgerflow/api/security/JwtService.java`

```java
@Service
public class JwtService {
    ...
}
```

---

## 9. Real example #6: Repositories (Spring Data IoC)

You wrote interfaces like:

`src/main/java/com/ledgerflow/api/user/UserRepository.java`
```java
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmail(String email);
}
```

You did **not** write an implementation class.

Spring Data JPA:
- detects repository interfaces
- creates proxy/implementation beans at runtime
- injects them where needed

That’s IoC/DI too.

---

## 10. What gets created by Spring in this project?

```mermaid
flowchart TD
    A[Spring Boot starts\nLedgerFlowApiApplication] --> B[Scan components]
    B --> C[Create beans]

    C --> C1[Controllers\nAuth/Wallet/Transfer]
    C --> C2[Services\nAuth/Wallet/Transfer/Jwt]
    C --> C3[Security\nSecurityConfig + JwtAuthenticationFilter]
    C --> C4[Repositories\nSpring Data JPA interfaces]
    C --> C5[Other beans\nPasswordEncoder, SecurityFilterChain, ObjectMapper etc.]

    C4 --> D[Inject into services]
    C2 --> E[Inject into controllers/filters/config]
    C3 --> F[Spring Security uses filter chain bean]
```

---

## 11. Request-time flow (with DI)

Example: `POST /api/transfers`

```mermaid
sequenceDiagram
    autonumber
    participant Client
    participant Security as JwtAuthenticationFilter (bean)
    participant Controller as TransferController (bean)
    participant Service as TransferService (bean)
    participant Repo as Repositories (beans)
    participant DB as PostgreSQL

    Client->>Security: HTTP request + Bearer token
    Security->>Security: uses injected JwtService
    Security->>Controller: request continues (authenticated)
    Controller->>Service: transferService.transfer(...)
    Service->>Repo: uses injected repositories
    Repo->>DB: SQL / JPA operations
    DB-->>Repo: results
    Repo-->>Service: entities
    Service-->>Controller: TransferResponse
    Controller-->>Client: HTTP response
```

Important: the objects in the middle were not created manually per request by your code. Spring wired them.

---

## 12. Why this is useful in LedgerFlow

### 1) Cleaner code
`TransferController` only handles HTTP. `TransferService` only handles business rules.

### 2) Easier testing
Because dependencies are injected, you can replace them in tests with mocks/fakes.
(Your project uses Spring Boot tests; the same design also supports Mockito unit tests.)

### 3) Loose coupling
`AuthService` depends on `PasswordEncoder` (an abstraction), not on `new BCryptPasswordEncoder()` everywhere.

### 4) Centralized configuration
Security and password encoding are configured in `SecurityConfig`.

### 5) Lifecycle/features from Spring
Because Spring manages beans, you also get features like:
- `@Transactional` (transaction management around service methods)
- security filter chain integration
- JPA repository auto-implementation
- exception handling via `@RestControllerAdvice`

---

## 13. Common annotations in this project (quick map)

| Annotation | Meaning | Example in this project |
|---|---|---|
| `@SpringBootApplication` | Starts Spring scanning/container | `LedgerFlowApiApplication` |
| `@RestController` | Web controller bean | `TransferController` |
| `@Service` | Service/business bean | `TransferService`, `JwtService` |
| `@Component` | Generic Spring-managed bean | `JwtAuthenticationFilter` |
| `@Configuration` | Bean config class | `SecurityConfig`, `OpenApiConfig` |
| `@Bean` | Method returns a Spring-managed object | `passwordEncoder()`, `securityFilterChain()` |
| `@RestControllerAdvice` | Global error handler bean | `GlobalExceptionHandler` |
| `JpaRepository` | Spring Data repository abstraction | `WalletRepository` etc. |

---

## 14. A quick “before vs after” mental model

### Before (manual)
```java
PasswordEncoder encoder = new BCryptPasswordEncoder();
JwtService jwtService = new JwtService();
UserRepository userRepository = ??? // hard to create manually
AuthService authService = new AuthService(userRepository, walletRepository, encoder, jwtService);
```

### After (Spring IoC/DI)
```java
@Service
public class AuthService {
    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService) { ... }
}
```

Spring handles the wiring.

---

## 15. One-sentence summary

**IoC** means Spring controls object creation and wiring.  
**DI** means Spring passes the required objects (dependencies) into your classes (mostly via constructors) so your classes don’t build them themselves.

In LedgerFlow, this is how controllers, services, security filters, and repositories are connected.
