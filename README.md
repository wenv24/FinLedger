# FinLedger

**FinLedger** 是一个基于 Spring Boot 3 + MySQL/PostgreSQL 的银行核心账务与转账服务，覆盖账户、存取款、转账、交易流水、并发控制、幂等处理和接口测试，并提供一个全中文的 Web 资金工作台。

项目定位为可运行、可测试、可部署的后端工程样板，而不是生产银行系统。

## 界面

主界面采用中文，包含登录/注册、账户总览、余额趋势、快捷存取款、转账核对、流水筛选和分页。

![登录页](docs/screenshots/login.png)

![账户工作台](docs/screenshots/dashboard.png)

## 功能

- 中文响应式 Web 工作台：登录/注册、账户总览、余额趋势、存取款、转账核对、流水筛选与分页
- 演示模式登录：任意账号 + 任意密码可进入，首次输入自动创建演示用户
- 用户注册、登录、JWT 鉴权、BCrypt 密码加密
- 账户开户、账户列表、余额与状态查询
- 存款、取款、转账
- 交易流水分页查询，支持类型、时间范围筛选
- 数据库事务 + 悲观锁，防止并发转账导致余额不一致
- `Idempotency-Key` 幂等令牌，避免重复提交产生重复交易
- `BigDecimal` + MySQL/PostgreSQL `DECIMAL(19,4)`，避免浮点精度问题
- 账务流水表 `ledger_entries`，记录每笔资金变动
- 全局异常处理、参数校验、统一错误结构
- Flyway 数据库迁移（MySQL / PostgreSQL 双数据库支持）
- JUnit 5 + H2 集成测试、Testcontainers MySQL 测试
- Docker Compose 一键启动 MySQL + 应用
- 免费公网部署：Render + Neon PostgreSQL

## 技术栈

| 层次 | 技术 |
| --- | --- |
| 语言 | Java 17 |
| 后端 | Spring Boot 3.3.1、Spring Security、Spring Data JPA |
| 前端 | 原生 HTML、CSS、JavaScript（无外部前端依赖） |
| 数据库 | MySQL 8.0、PostgreSQL（免费云部署）、H2（dev/test） |
| 数据库迁移 | Flyway |
| 鉴权 | JWT（JJWT 0.12.6）、BCrypt |
| 测试 | JUnit 5、MockMvc、Testcontainers |
| 构建/部署 | Maven、Docker、Docker Compose、魔搭创空间、Render、Neon |

## 演示登录

项目默认开启演示登录（`DEMO_LOGIN_ENABLED=true`）：

- 在登录页输入**任意非空账号 + 任意密码**即可进入
- 如果账号不存在，系统会自动创建一个演示用户
- 该模式会绕过密码校验，仅用于本地展示和面试演示
- 正式环境请设置 `DEMO_LOGIN_ENABLED=false`，恢复真实的密码校验

## 免费上线

### 方案一：魔搭创空间（国内访问，推荐）

不需要 Neon，不需要外部数据库：

- 使用魔搭 Docker 创空间的免费 CPU 环境
- 数据库使用 H2 文件模式，写入 `/mnt/workspace`
- 应用监听平台要求的 7860 端口
- 需要绑定阿里云账号并完成实名认证
- 完整步骤见 [MODELSCOPE.md](MODELSCOPE.md)

### 方案二：Render + Neon

- 仓库根目录包含 `render.yaml`
- 已提供 `postgres` profile 与 PostgreSQL 建表迁移
- 完整步骤见 [DEPLOY.md](DEPLOY.md)

部署后任何人都可以通过免费 HTTPS 地址访问中文工作台。公开站点建议设置 `DEMO_LOGIN_ENABLED=false`，让访客正常注册登录；若要保留“任意账号密码进入”的沙盒体验，请只使用虚构数据。

## 快速开始

### 1. Docker Compose（推荐）

```bash
docker compose up --build
```

启动后：

- 中文工作台: <http://localhost:8080>
- 健康检查: <http://localhost:8080/actuator/health>

默认使用 `mysql` profile，Flyway 会在 MySQL 中创建表结构。

### 2. 本地开发（H2，无需安装 MySQL）

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

`dev` profile 使用内存 H2，Hibernate 自动建表，适合快速调试接口。

### 3. 本地 MySQL

```bash
export DB_URL='jdbc:mysql://localhost:3306/finledger?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC'
export DB_USERNAME=finledger
export DB_PASSWORD=finledger
./mvnw spring-boot:run -Dspring-boot.run.profiles=mysql
```

首次运行前需要创建数据库：

```sql
CREATE DATABASE finledger CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

### 4. 运行测试

```bash
./mvnw test
```

- `AuthAndBankingIntegrationTest`：注册、登录、开户、存款、转账、幂等、流水、权限和余额校验
- `TransferConcurrencyTest`：并发转账下余额一致性测试
- `MySqlTestcontainersTest`：使用 Testcontainers 启动 MySQL，验证 Flyway 和 JPA schema；本机没有 Docker 时自动跳过

## API

所有业务接口都需要：

```http
Authorization: Bearer <token>
```

存款、取款、转账接口还必须携带：

```http
Idempotency-Key: <unique-key>
```

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/register` | 注册并返回 token |
| POST | `/api/auth/login` | 登录并返回 token |
| GET | `/api/accounts` | 当前用户的账户列表 |
| POST | `/api/accounts` | 开户，默认币种 CNY |
| GET | `/api/accounts/{accountNumber}` | 查询账户余额和状态 |
| POST | `/api/accounts/{accountNumber}/deposit` | 存款 |
| POST | `/api/accounts/{accountNumber}/withdraw` | 取款 |
| POST | `/api/transfers` | 转账 |
| GET | `/api/accounts/{accountNumber}/transactions` | 交易流水，支持分页和筛选 |

### 调用示例

```bash
# 注册
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"Password123!","fullName":"Alice"}'

# 登录，取返回中的 token
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"Password123!"}'

# 开户
curl -X POST http://localhost:8080/api/accounts \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"currency":"CNY"}'

# 存款
curl -X POST http://localhost:8080/api/accounts/$ACCOUNT/deposit \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: deposit-001" \
  -H "Content-Type: application/json" \
  -d '{"amount":1000.00,"description":"Initial deposit"}'

# 转账
curl -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: transfer-001" \
  -H "Content-Type: application/json" \
  -d '{"fromAccountNumber":"FL...","toAccountNumber":"FL...","amount":300.00,"description":"Rent share"}'

# 流水分页
curl "http://localhost:8080/api/accounts/$ACCOUNT/transactions?page=0&size=20" \
  -H "Authorization: Bearer $TOKEN"
```

## Postman

导入 [postman/FinLedger.postman_collection.json](postman/FinLedger.postman_collection.json)，按以下顺序运行：

1. 注册 或 登录（自动保存登录令牌）
2. 开立账户 A / 开立账户 B（自动保存账户号）
3. 存款
4. 转账
5. 交易流水

## 核心设计

### 幂等

- 请求头 `Idempotency-Key` 必填，最长 80 字符
- `transactions.idempotency_key` 建唯一索引
- 首次请求创建交易并返回 `201 Created`
- 重复请求返回原交易，状态码 `200 OK`，不会再次扣款
- 幂等键归属于发起用户，其他用户不能复用

### 并发转账

转账在同一数据库事务中完成：

1. 按账户号排序后依次加锁，避免死锁
2. 使用 `SELECT ... FOR UPDATE` 悲观锁锁定转出/转入账户
3. 校验账户归属、状态、币种和余额
4. 更新双方余额
5. 写入交易记录和两条账务流水
6. 任一步失败则整体回滚

### 金额精度

- Java 使用 `BigDecimal`
- 数据库使用 `DECIMAL(19,4)`
- 不使用 `double`/`float`，避免金额精度丢失

### 账务流水

`ledger_entries` 记录每笔交易对账户的影响：

- `DEPOSIT`：账户 `CREDIT`
- `WITHDRAW`：账户 `DEBIT`
- `TRANSFER`：转出账户 `DEBIT`，转入账户 `CREDIT`

流水保存交易后的余额，便于审计和对账。

## 数据模型

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : owns
    USERS ||--o{ TRANSACTIONS : initiates
    ACCOUNTS ||--o{ TRANSACTIONS : from_account
    ACCOUNTS ||--o{ TRANSACTIONS : to_account
    TRANSACTIONS ||--o{ LEDGER_ENTRIES : produces
    ACCOUNTS ||--o{ LEDGER_ENTRIES : records

    USERS {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar role
        datetime created_at
    }
    ACCOUNTS {
        bigint id PK
        varchar account_number UK
        bigint user_id FK
        decimal balance
        varchar currency
        varchar status
        bigint version
        datetime created_at
    }
    TRANSACTIONS {
        bigint id PK
        varchar reference_no UK
        varchar type
        varchar status
        decimal amount
        bigint from_account_id FK
        bigint to_account_id FK
        bigint initiated_by_user_id FK
        varchar idempotency_key UK
        varchar description
        datetime created_at
    }
    LEDGER_ENTRIES {
        bigint id PK
        bigint transaction_id FK
        bigint account_id FK
        varchar direction
        decimal amount
        decimal balance_after
        datetime created_at
    }
```

## 项目结构

```text
FinLedger
├── src/main/java/com/finledger
│   ├── config          # Security、JWT filter、WebConfig、CORS
│   ├── domain          # User / Account / Transaction / LedgerEntry
│   ├── dto             # 请求与响应对象
│   ├── exception       # 业务异常
│   ├── repository      # Spring Data JPA
│   ├── service         # 认证、账户、资金与账务逻辑
│   └── web             # REST controller 与全局异常处理
├── src/main/resources
│   ├── application.yml
│   ├── application-dev.yml
│   ├── application-mysql.yml
│   ├── application-postgres.yml
│   ├── application-modelscope.yml
│   ├── application-test.yml
│   ├── db/migration/V1__init.sql
│   ├── db/migration/postgres/V1__init.sql
│   └── static
│       ├── index.html
│       ├── favicon.svg
│       ├── css/styles.css
│       └── js/app.js
├── docs/screenshots
├── postman/FinLedger.postman_collection.json
├── src/test/java/com/finledger
├── Dockerfile
├── docker-compose.yml
├── docker.yaml
├── render.yaml
├── DEPLOY.md
├── MODELSCOPE.md
└── pom.xml
```

## 安全说明

- Demo 默认 JWT secret 仅供本地使用，部署前必须设置随机 `JWT_SECRET`
- 演示登录默认开启，任意密码可登录已有账号；生产环境必须设置 `DEMO_LOGIN_ENABLED=false`
- 密码使用 BCrypt 存储
- 接口按登录用户校验账户归属
- 生产环境建议增加 refresh token、登录限流、审计日志、HTTPS、密钥管理、数据库备份和监控

## 已知范围

这是一个面向学习和面试展示的银行核心服务，不包含真实支付通道、KYC、利息计算、手续费、跨币种兑换、分布式事务和消息队列。前端为原生 HTML/CSS/JavaScript 实现的单页演示工作台。

## 参考

项目在领域建模和工程结构上参考了以下 MIT 开源项目：

- [abhi9720/BankingPortal-API](https://github.com/abhi9720/BankingPortal-API)

FinLedger 使用独立的代码实现，重点补充了幂等令牌、悲观锁、账务流水和测试；中文工作台为独立设计与实现，未复用参考项目的界面。

## License

[MIT](LICENSE)
