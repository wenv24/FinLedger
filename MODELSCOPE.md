# 魔搭（ModelScope）创空间部署指南

方案说明：

- **不需要 Neon**
- **不需要 Render**
- **不需要外部数据库**
- 使用魔搭创空间的免费 CPU Docker 环境
- 数据库使用内置 H2 文件数据库，文件放在平台持久化目录 `/mnt/workspace` 下

> 前置条件：魔搭创空间的 Docker 类型需要先完成 **绑定阿里云账号 + 阿里云实名认证**。如果这个步骤无法完成，Docker 创空间无法构建和启动。
>
> 免费创空间适合作品展示和低并发演示，可能休眠、冷启动和受免费配额限制，不要用来保存真实资金或真实个人信息。

## 1. 创建 Docker 创空间

1. 登录 <https://www.modelscope.cn>。
2. 进入「创空间」→「创建创空间」。
3. 名称填写 `FinLedger`，可见性选择公开。
4. SDK/类型选择 **Docker**。
5. 资源选择免费 CPU 环境。
6. 创建完成后，从页面复制你的创空间 Git 地址，类似：

```text
https://www.modelscope.cn/studios/<你的用户名>/FinLedger.git
```

## 2. 推送代码

在本地项目目录执行：

```powershell
cd "D:\Desktop\豆包工作区\FinLedger"
git remote add modelscope https://www.modelscope.cn/studios/<你的用户名>/FinLedger.git
git push modelscope main:master
```

说明：

- 本地分支是 `main`，魔搭创空间仓库默认分支通常是 `master`，所以要写成 `main:master`
- 如果已经添加过 `modelscope` 远程，改用：

```powershell
git remote set-url modelscope https://www.modelscope.cn/studios/<你的用户名>/FinLedger.git
```

- 推送时会要求登录：用户名填 `oauth2`，密码填魔搭的 **Git 访问令牌**（不是账号登录密码）
- 访问令牌在 <https://modelscope.cn/my/myaccesstoken> 创建，需要包含写权限
- 如果创空间仓库已有初始化文件导致推送被拒绝，可以在确认新创空间没有重要文件后使用 `git push modelscope main:master --force`

仓库中必须包含：

```text
docker.yaml
Dockerfile
src/
pom.xml
```

其中 `docker.yaml` 已经准备好：

```yaml
dockerfile: Dockerfile
```

## 3. 配置环境变量

在创空间设置页面添加：

| 变量 | 值 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `modelscope` |
| `DEMO_LOGIN_ENABLED` | `false` |
| `JWT_SECRET` | 至少 32 个字符的随机字符串 |

说明：

- `SPRING_PROFILES_ACTIVE=modelscope`：启用 H2 文件数据库和 7860 端口配置
- `DEMO_LOGIN_ENABLED=false`：公开站点使用正常的邮箱 + 密码注册登录
- 如果想让访客输入任意账号密码直接进入，可以改成 `true`，但只能放虚构数据
- `JWT_SECRET` 必须至少 32 字节，建议用 64 位随机字符串

应用已经在 `modelscope` profile 中监听平台要求的 `7860` 端口，不需要额外设置 `PORT`。

## 4. 构建并上线

1. 在创空间页面点击「上线」或「重启」。
2. 首次 Docker 构建需要下载 Maven 依赖，通常需要几分钟。
3. 构建成功后，打开创空间的「服务地址」。
4. 第一次访问通常需要等待启动完成。
5. 公开站建议先注册一个账号，再登录测试存款、转账、流水页面。

## 数据库和持久化

当前配置：

```text
/mnt/workspace/finledger.mv.db
```

应用使用 H2 文件模式，数据库文件放在 `/mnt/workspace`。这个目录是魔搭提供的持久化目录，创空间重启时不会像普通容器目录那样直接清空。

注意事项：

- 迁移、重命名创空间时数据可能丢失
- 免费环境没有数据库备份服务
- 数据量增长后 H2 的并发能力有限
- 需要长期稳定数据时，建议以后换成外部 PostgreSQL/MySQL 或对象存储备份

如果服务启动后出现数据库写入失败，请先检查创空间是否有 `/mnt/workspace` 写权限，并查看构建/运行日志。

## 常见问题

### 构建时报缺少 docker.yaml

确认仓库根目录存在 `docker.yaml`，内容为：

```yaml
dockerfile: Dockerfile
```

### 构建失败，提示需要绑定阿里云 / 实名认证

这是魔搭 Docker 创空间的平台要求，需要先在账号设置中完成阿里云绑定和实名认证。

### 页面打不开或一直加载

第一次启动需要等待；如果创空间休眠，首次访问需要重新唤醒。查看运行日志，确认出现：

```text
Tomcat started on port 7860
Started FinLedgerApplication
```

### 数据重启后消失

确认应用使用的是 `modelscope` profile，而不是默认的 `dev` profile。`dev` 使用内存 H2，重启会清空；`modelscope` 使用 `/mnt/workspace/finledger` 文件数据库。

### 想要正常登录而不是任意账号进入

设置：

```text
DEMO_LOGIN_ENABLED=false
```

此时登录页会自动显示“邮箱”和“请使用注册邮箱和密码登录”，不会再显示演示登录提示。
