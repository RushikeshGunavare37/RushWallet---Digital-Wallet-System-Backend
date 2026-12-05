# Wallet System with Idempotency & Concurrency

A backend wallet management system built with **Java 17**, **Spring Boot 3**, **Spring Security (JWT)**, **Spring Data JPA**, and **MySQL**. The application provides user registration with profile details (`name`, `mobileNumber`, `birthDate`), JWT-based authentication, profile and password management, idempotent deposits, withdrawals, and peer-to-peer transfers (by email or mobile number) with sender/recipient name snapshots on every transaction, pessimistic row-level locking to prevent race conditions and deadlocks, and role-based administrative endpoints.

---

## Tech Stack

* **Language:** Java 17
* **Framework:** Spring Boot 3.x (Spring Web, Spring Security, Spring Data JPA, Spring Validation, Spring Boot Actuator)
* **Authentication:** Stateless JWT (`io.jsonwebtoken` / JJWT) with token-version revocation, rotating refresh tokens, & `BCryptPasswordEncoder`
* **Database & Migrations:** MySQL 8.0+ (`wallet_db` for runtime, `wallet_test_db` for `test` profile) managed with **Flyway** (`ddl-auto=validate`)
* **API Docs & Observability:** `springdoc-openapi` Swagger UI (`/swagger-ui.html`), `/actuator/health`, correlation `X-Request-Id` MDC logging
* **Build & Testing:** Maven, JUnit 5, Spring Boot Test (`MockMvc`), multi-threaded concurrency tests

---

## Requirements

* **JDK 17+**
* **Maven 3.8+** (or IDE-bundled Maven wrapper)
* **MySQL 8.0+**

---

## Configuration

Configure runtime properties in `src/main/resources/application.properties` (or override via environment variables):

```properties
spring.application.name=wallet-system
server.port=${SERVER_PORT:8080}

spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3306/wallet_db?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Kolkata}
spring.datasource.username=${DB_USERNAME:root}
spring.datasource.password=${DB_PASSWORD:030702}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

spring.jpa.hibernate.ddl-auto=validate
spring.jpa.open-in-view=false

spring.flyway.enabled=true
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=1

app.jwt.secret=${JWT_SECRET:ChangeThisDevelopmentSecretKeyToAtLeastThirtyTwoCharacters!}
app.jwt.expiration-ms=${JWT_EXPIRATION_MS:86400000}
app.jwt.refresh-expiration-ms=${JWT_REFRESH_EXPIRATION_MS:604800000}
app.auth.reset-token-expiration-minutes=${AUTH_RESET_TOKEN_MINUTES:15}
app.cors.allowed-origins=${CORS_ALLOWED_ORIGINS:http://localhost:*,http://127.0.0.1:*}
app.rate-limit.enabled=${RATE_LIMIT_ENABLED:true}
app.rate-limit.auth-max-requests=${RATE_LIMIT_AUTH_MAX:30}
app.rate-limit.window-seconds=${RATE_LIMIT_WINDOW_SECONDS:60}
app.wallet.max-transaction-amount=${WALLET_MAX_TX_AMOUNT:100000.00}
app.wallet.daily-outgoing-limit=${WALLET_DAILY_OUTGOING_LIMIT:250000.00}
```

> **Note:** Flyway migrations live in `src/main/resources/db/migration/` (`V1__initial_schema.sql`, `V2__security_and_ledger_enhancements.sql`). Existing `wallet_db` instances are baselined at V1 automatically and migrated to V2.

---

## Running Locally

1. Ensure your local MySQL server is running and credentials match `src/main/resources/application.properties`.
2. Start the application:
   ```bash
   mvn spring-boot:run
   ```
3. The API will be available at `http://localhost:8080`.
4. CORS is enabled for `http://localhost:*` and `http://127.0.0.1:*` so the standalone frontend (`rushwallet-frontend`, default `http://localhost:5173`) can connect independently. See `../rushwallet-frontend/README.md` (or `../../rushwallet-frontend/README.md`) to start the web UI.

---

## API Reference

### 1. Authentication (Public)

#### Register User
Creates a new `USER` account along with an initialized `ACTIVE` zero-balance wallet.

* **Endpoint:** `POST /auth/register`
* **Request Body:**
  ```json
  {
    "name": "Alice Smith",
    "email": "alice@example.com",
    "password": "Password123",
    "mobileNumber": "+919876543210",
    "birthDate": "1998-05-14"
  }
  ```
  * `name`: 2–100 characters
  * `password`: 8–72 characters
  * `mobileNumber`: 10–15 digits (optional leading `+`; spaces/dashes normalized, unique across users)
  * `birthDate`: `YYYY-MM-DD` in the past (not before `1900-01-01`)
* **Response (`201 Created`):**
  ```json
  {
    "token": "<jwt-token>",
    "tokenType": "Bearer",
    "userId": 1,
    "name": "Alice Smith",
    "email": "alice@example.com",
    "mobileNumber": "+919876543210",
    "birthDate": "1998-05-14",
    "role": "USER"
  }
  ```

#### Login
Authenticates an existing user and issues a JWT bearer token.

* **Endpoint:** `POST /auth/login`
* **Request Body:**
  ```json
  {
    "email": "alice@example.com",
    "password": "Password123"
  }
  ```
* **Response (`200 OK`):** Same shape as registration (`AuthResponse`, including `token` and `refreshToken`).

#### Refresh Access Token (with Reuse Detection)
* **Endpoint:** `POST /auth/refresh`
* **Request Body:** `{ "refreshToken": "<refresh-token>" }`
* **Response (`200 OK`):** Issues a rotated `AuthResponse` (`token` + new `refreshToken`). Reusing a revoked token invalidates all active sessions for that user.

#### Logout
* **Endpoint:** `POST /auth/logout`
* **Request Body (optional):** `{ "refreshToken": "<refresh-token>" }` — revokes the refresh token and increments `tokenVersion` when authenticated, invalidating active JWTs immediately.

#### Forgot & Reset Password
* **Forgot Password:** `POST /auth/forgot-password` with `{ "email": "alice@example.com" }` (always returns `200 OK` to prevent email enumeration; dispatches via `PasswordResetNotifier`).
* **Reset Password:** `POST /auth/reset-password` with `{ "token": "<reset-token>", "newPassword": "NewPassword123" }` (invalidates old JWTs and refresh tokens).

> All `POST /auth/**` endpoints are protected by `AuthRateLimitFilter` (`429 Too Many Requests` + `Retry-After`).

---

### 2. User Profile (Authenticated)

#### Get Current User Profile
* **Endpoint:** `GET /user/me`
* **Response (`200 OK`):**
  ```json
  {
    "id": 1,
    "name": "Alice Smith",
    "email": "alice@example.com",
    "mobileNumber": "+919876543210",
    "birthDate": "1998-05-14",
    "role": "USER",
    "createdAt": "2026-12-02T14:55:00",
    "updatedAt": "2026-12-02T14:55:00"
  }
  ```

#### Update Profile
* **Endpoint:** `PUT /user/me`
* **Request Body:**
  ```json
  {
    "name": "Alice Updated",
    "mobileNumber": "9876500000",
    "birthDate": "1998-05-15"
  }
  ```

#### Change Password
* **Endpoint:** `PUT /user/password`
* **Request Body:**
  ```json
  {
    "currentPassword": "Password123",
    "newPassword": "NewPassword123"
  }
  ```

---

### 3. Wallet Operations (Authenticated)

All `/wallet/**` endpoints require:
```http
Authorization: Bearer <token>
```

#### Get Current User Wallet
* **Endpoint:** `GET /wallet`
* **Response (`200 OK`):**
  ```json
  {
    "walletId": 1,
    "userId": 1,
    "name": "Alice Smith",
    "email": "alice@example.com",
    "mobileNumber": "+919876543210",
    "balance": 0.00,
    "status": "ACTIVE",
    "version": 0,
    "createdAt": "2026-12-02T14:55:00"
  }
  ```

#### Wallet Summary
* **Endpoint:** `GET /wallet/summary`
* **Response (`200 OK`):** Returns current balance, wallet status, `totalCredited`, `totalDebited`, and `transactionCount`.

#### Add Money (Idempotent)
Credits funds to the authenticated user's wallet. Requires a unique `Idempotency-Key` header.

* **Endpoint:** `POST /wallet/add`
* **Request Body:**
  ```json
  {
    "amount": 500.00,
    "description": "Salary deposit"
  }
  ```
* **Response (`200 OK`):**
  ```json
  {
    "id": 1,
    "referenceId": "a1b2c3d4-...",
    "fromWalletId": null,
    "toWalletId": 1,
    "senderName": null,
    "senderEmail": null,
    "recipientName": "Alice Smith",
    "recipientEmail": "alice@example.com",
    "amount": 500.00,
    "fromBalanceAfter": null,
    "toBalanceAfter": 500.00,
    "type": "ADD",
    "status": "SUCCESS",
    "description": "Salary deposit",
    "createdAt": "2026-12-02T15:00:00",
    "idempotencyKey": "alice-add-001"
  }
  ```

#### Withdraw Money (Idempotent)
Debits funds from the authenticated user's wallet. Requires a unique `Idempotency-Key` header.

* **Endpoint:** `POST /wallet/withdraw`
* **Request Body:**
  ```json
  {
    "amount": 100.00,
    "description": "ATM cashout"
  }
  ```

#### Transfer Money (Idempotent)
Transfers funds from the authenticated user's wallet to another registered user's wallet. Recipients can be identified by `recipientEmail`, `recipientMobileNumber`, or both.

* **Endpoint:** `POST /wallet/transfer`
* **Request Body:**
  ```json
  {
    "recipientEmail": "bob@example.com",
    "amount": 125.00,
    "description": "Dinner split"
  }
  ```
  *(Or pass `"recipientMobileNumber": "9123456789"` instead of `recipientEmail`.)*
* **Response (`200 OK`):**
  ```json
  {
    "id": 2,
    "referenceId": "e5f6g7h8-...",
    "fromWalletId": 1,
    "toWalletId": 2,
    "senderName": "Alice Smith",
    "senderEmail": "alice@example.com",
    "recipientName": "Bob Jones",
    "recipientEmail": "bob@example.com",
    "amount": 125.00,
    "fromBalanceAfter": 375.00,
    "toBalanceAfter": 125.00,
    "type": "TRANSFER",
    "status": "SUCCESS",
    "description": "Dinner split",
    "createdAt": "2026-12-02T15:02:00",
    "idempotencyKey": "alice-transfer-001"
  }
  ```

#### Transaction History & Lookup
* **Endpoint:** `GET /wallet/transactions?page=0&size=10&type=TRANSFER&direction=OUTGOING&from=2026-12-01T00:00:00&to=2026-12-31T23:59:59`
  * Optional query filters: `type` (`ADD`, `TRANSFER`, `WITHDRAW`), `direction` (`ALL`, `INCOMING`, `OUTGOING`), `from`, `to` (ISO-8601 date-time).
* **Single Transaction:** `GET /wallet/transactions/{id}` (accessible only to the sender or recipient).

---

### 4. Admin Operations (`ROLE_ADMIN` Required)

To promote an existing user to `ADMIN` for local testing:

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'admin@example.com';
```
Log in again via `POST /auth/login` to obtain a fresh JWT with `ROLE_ADMIN` privileges.

* **List All Users:** `GET /admin/users?page=0&size=20`
* **List All Wallets:** `GET /admin/wallets?page=0&size=20`
* **Freeze / Unfreeze Wallet:**
  * `PATCH /admin/wallets/{walletId}/freeze`
  * `PATCH /admin/wallets/{walletId}/unfreeze`
* **List / Filter All Transactions:** `GET /admin/transactions?page=0&size=20&type=TRANSFER&status=SUCCESS&email=bob@example.com`

---

### 5. Observability & API Documentation

* **Health Check (Public):** `GET /actuator/health`
* **Metrics & Info (`ROLE_ADMIN`):** `GET /actuator/info`, `GET /actuator/metrics`
* **Swagger / OpenAPI UI:** `http://localhost:8080/swagger-ui.html`
* **Correlation ID:** Every request accepts/returns `X-Request-Id` and attaches `requestId` to SLF4J MDC logs.

---

## Running Tests

Execute the integration and context test suite via Maven (uses `wallet_test_db` in `src/test/resources/application-test.properties`):

```bash
mvn test
```
