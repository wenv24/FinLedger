# 免费上线指南

> 如果无法注册 Neon，可以改用魔搭创空间（Docker + 内置 H2 文件数据库），不需要外部数据库，步骤见 [MODELSCOPE.md](MODELSCOPE.md)。

目标：把 FinLedger 部署成一个任何访客都能打开的 HTTPS 网站，**不购买服务器、不购买数据库、不配置付费套餐**。

推荐组合：

- **应用**：Render 免费 Web Service（Docker）
- **数据库**：Neon 免费 PostgreSQL
- **代码**：GitHub

> 免费资源会休眠、重启和限额，只适合个人作品展示与面试演示，不要用于真实资金或真实用户数据。
> Render 免费 Postgres 创建 30 天后会过期，所以这里使用 Neon 免费 PostgreSQL；项目已经新增 `postgres` profile 和 PostgreSQL 迁移脚本。

## 架构

```text
浏览器
  │ HTTPS
  ▼
Render Free Web Service（Docker，512MB）
  │ SSL
  ▼
Neon Free PostgreSQL（1GB）
```

首次部署时，Spring Boot 使用 `postgres` profile 启动，Flyway 自动创建表结构；之后所有访问都连接同一个 Neon 数据库。

## 1. 把代码推送到 GitHub

在 GitHub 创建空仓库 `FinLedger`，然后在本地项目目录执行：

```powershell
git remote add origin https://github.com/wenv24/FinLedger.git
git push -u origin main
```

如果已经配置过 `origin`，直接执行：

```powershell
git push -u origin main
```

仓库需要包含 `Dockerfile`、`render.yaml` 和 `src/main/resources/db/migration/postgres`。

## 2. 创建 Neon 免费 PostgreSQL

1. 打开 <https://neon.tech>，注册免费账号。
2. 新建项目，数据库名建议填 `finledger`，区域选择离用户最近的区域（国内访问优先 Singapore）。
3. 在概览页复制连接信息。
4. 你会看到类似：

```text
postgresql://neondb_owner:密码@ep-xxx.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
```

需要拆成三项：

```text
DB_URL      = jdbc:postgresql://ep-xxx.ap-southeast-1.aws.neon.tech/neondb?sslmode=require
DB_USERNAME = neondb_owner
DB_PASSWORD = 密码
```

注意：`DB_URL` 必须以 `jdbc:postgresql://` 开头，不能直接粘贴 Neon 的 `postgresql://` 字符串。

## 3. 用 Render Blueprint 部署

1. 打开 <https://render.com>，注册免费账号。
2. 点击 **New → Blueprint**，选择刚才的 GitHub 仓库。
3. Render 会读取仓库根目录的 `render.yaml`。
4. 按提示填写三个密钥环境变量：

| 变量 | 内容 |
| --- | --- |
| `DB_URL` | 上面生成的 `jdbc:postgresql://...` |
| `DB_USERNAME` | Neon 用户名 |
| `DB_PASSWORD` | Neon 密码 |

5. `JWT_SECRET` 会由 Render 自动生成，不需要手动填写。
6. 检查 `DEMO_LOGIN_ENABLED`：

   - 公开作品集建议保持 `false`：访客需要注册邮箱和密码后使用。
   - 如果想保留“任意账号 + 任意密码直接进入”的演示体验，改成 `true`。此时任何人都可以进入已有演示账号，**只能放 fake 数据**。

7. 点击部署，等待 Docker 构建完成。成功后 Render 会给出一个：

```text
https://finledger-xxxx.onrender.com
```

这就是所有人都可以访问的网站地址，HTTPS 自动配置。

8. 第一次打开页面后注册账号，或者把 `DEMO_LOGIN_ENABLED` 设为 `true` 后直接输入任意账号密码。

## 4. 检查部署

Render 部署日志里应该能看到类似：

```text
Successfully applied 1 migration to schema "public"
Tomcat started on port 10000
Started FinLedgerApplication
```

健康检查地址：

```text
https://你的地址/actuator/health
```

返回 `{"status":"UP"}` 即部署成功。

## 免费套餐的真实限制

Render 免费 Web Service：

- 512MB 内存，单实例，不能扩容
- 无持久化磁盘，重启/重新部署会丢失容器内文件（数据库不受影响）
- 15 分钟没有访问会休眠，下一次访问约需 30–60 秒唤醒
- 每月 750 个免费实例小时；流量或构建分钟超出免费额度会限制服务
- 免费子域名 `*.onrender.com`，HTTPS 免费

Neon 免费 PostgreSQL：

- 每个项目 1GB 存储
- 每月 100 CU-hours 计算额度
- 超出额度后暂停，不会自动扣费
- 没有付费备份，不要存真实数据

## 备用平台：Koyeb 免费实例

如果 Render 注册时要求额外验证，可以使用 Koyeb：

- 一个免费 Web Service
- 512MB RAM、0.1 vCPU、2GB SSD
- 没有访问时会缩容到 0，下一次访问冷启动
- 官方文档说明免费实例不需要信用卡

部署步骤：

1. Koyeb 用 GitHub 登录，新建 Web Service，连接 `FinLedger` 仓库。
2. 选择 Docker 构建，端口填 `8080`。
3. 环境变量与上面相同：
   `SPRING_PROFILES_ACTIVE=postgres`、`DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`、`DEMO_LOGIN_ENABLED`。
4. 选择 Frankfurt 或 Washington 区域，创建后即可获得 `*.koyeb.app` 地址。

## 常见问题

### 打开时一直转圈 / 等待很久

Render 免费服务休眠后的冷启动，通常等待 30–60 秒；刷新一次即可。

### 部署成功但页面报数据库连接失败

检查：

- `DB_URL` 是否是 `jdbc:postgresql://...`，而不是 `postgresql://...`
- 是否包含 `sslmode=require`
- `DB_USERNAME`、`DB_PASSWORD` 是否复制完整
- Neon 项目和 Render 服务是否使用相近区域

### 为什么不用 Render 免费 Postgres？

Render 免费 Postgres 创建 30 天后会过期；Neon 免费版没有 30 天限制，所以更适合长期展示。

### 网站会不会收费？

只要不升级付费套餐、不启用付费功能，上述组合在免费额度内不会产生费用。Render 超出免费带宽/实例小时、Neon 超出免费额度时，通常会被暂停而不是自动转为收费；仍建议在控制台查看用量提醒。
