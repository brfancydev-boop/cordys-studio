# 本地隔离开发环境配置说明（脱敏）

记录日期：2026-12-25（W01.4 补齐）

本文说明 `D:\CordysStudio` 开发副本在本机（Windows）如何用**独立数据库 + 独立文件目录**运行原版后端与 Web，以及哪些配置属于敏感信息、如何脱敏管理。所有口令均以占位符表示，真实值只保存在仓库外的本机文件里。

## 1. 基本原则

- **配置不进仓库**：真实配置文件位于 `D:\cordys-studio-data\conf\cordys-crm.properties`，在仓库目录之外，不会被 `git add`/`git commit` 带上。
- **口令不落文档**：数据库口令、`admin` 口令、GitHub PAT、RSA 会话凭据等只存在于本机配置文件或运行期内存，本文、`baseline.md`、提交记录中一律不写真实值。
- **隔离**：开发副本使用独立库 `cordys-studio` 与独立目录 `D:\cordys-studio-data\`，不触碰原实例使用的 `cordys-crm` 库和 `D:\opt\cordys\`、`D:\cordys-data\`。
- **示例即模板**：下面的配置块可直接另存为新环境的配置文件，把 `<...>` 占位符替换为本机真实值即可。

## 2. 目录结构

```text
D:\cordys-studio-data\
├─ conf\cordys-crm.properties      # 隔离环境实际配置（不提交，含口令）
├─ files\                          # 附件根目录（通过目录联接暴露为 D:\opt\cordys\data\files）
│  ├─ 100001\pic\<资源id>\<附件id>\<文件名>
│  └─ tmp\<附件id>\<文件名>         # 临时上传区
├─ logs\                           # 后端日志（backend-stdout.log 等）
├─ start-studio-backend.cmd
├─ start-studio-frontend.cmd
└─ w01*_*.py                       # 冒烟/复查脚本（本机测试用，不提交）
```

后端代码中有两处路径在 Windows 上是按「当前盘根目录」解析的：

| 代码中的路径 | Windows 实际位置 | 处理方式 |
| --- | --- | --- |
| `/opt/cordys/conf/cordys-crm.properties`（`logback-spring.xml` 写死） | `D:\opt\cordys\conf\cordys-crm.properties` | 放置配置文件（只影响日志配置读取，业务配置由启动参数显式注入） |
| `/opt/cordys/data/files`（`DefaultRepositoryDir.DEFAULT_DIR`） | `D:\opt\cordys\data\files` | 目录联接（Junction）指向 `D:\cordys-studio-data\files` |

目录联接创建命令（PowerShell，管理员可不需要）：

```powershell
New-Item -ItemType Directory -Force D:\opt\cordys\data | Out-Null
cmd /c mklink /J D:\opt\cordys\data\files D:\cordys-studio-data\files
```

## 3. 配置模板（脱敏）

`D:\cordys-studio-data\conf\cordys-crm.properties` 的脱敏模板：

```properties
# 数据源：指向隔离库 cordys-studio（不要用生产库）
spring.datasource.url=jdbc:mysql://127.0.0.1:3306/cordys-studio?autoReconnect=false&useUnicode=true&characterEncoding=UTF-8&characterSetResults=UTF-8&zeroDateTimeBehavior=convertToNull&allowPublicKeyRetrieval=true&useSSL=false&sessionVariables=sql_mode=%27STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION%27
spring.datasource.username=<MYSQL_USER>
spring.datasource.password=<MYSQL_PASSWORD>

# Redis（本机无密码时不要写 password 这一行，空串也会触发 AUTH）
spring.data.redis.host=127.0.0.1
spring.data.redis.port=6379
# spring.data.redis.password=<REDIS_PASSWORD>   # 仅在 Redis 开启密码时保留

logging.file.path=D:/cordys-studio-data/logs
logger.sql.level=info
spring.session.timeout=30d

cordys.crm.url=http://127.0.0.1:8081
spring.mvc.async.request-timeout=60000
```

| 配置键 | 说明 | 敏感级别 |
| --- | --- | --- |
| `spring.datasource.url` / `username` / `password` | 隔离库连接信息；库名固定 `cordys-studio` | 口令为敏感 |
| `spring.data.redis.host` / `port` / `password` | 本机 Redis；无密码时**不写** `password` 行 | 口令为敏感 |
| `logging.file.path` | 后端日志目录，与旧实例分开 | 一般 |
| `cordys.crm.url` | 后端自身地址（`/front` 代理目标） | 一般 |
| `spring.session.timeout` | 会话有效期 | 一般 |
| `logger.sql.level` | SQL 日志级别 | 一般 |

说明：`installer/conf/cordys-crm.properties` 是上游安装包模板（含 `*.embedded.enabled=true` 等容器内配置），本地开发不直接使用它；上表只保留本地实际用到的键。

## 4. 建库与初始化

```sql
CREATE DATABASE `cordys-studio` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
```

- 表结构与基础数据由后端启动时 Flyway 自动迁移（共 169 张表）。
- 初始管理员为 `admin`，初始口令见上游默认值；**首次登录后必须立即修改**，新口令只记录在密码管理器/本机，不写入仓库文档。
- 默认客户表单不含附件字段；隔离库中通过表单设计接口追加了 1 个 `ATTACHMENT` 字段（id `536478085701181599`，名称「附件」），只影响 `cordys-studio` 库。

## 5. 启动方式

后端（`start-studio-backend.cmd` 等价命令）：

```bat
cd /d D:\CordysStudio
java -Xmx768m -Dfile.encoding=UTF-8 -jar backend\app\target\app-main.jar ^
  --spring.config.additional-location=file:D:/cordys-studio-data/conf/cordys-crm.properties
```

前端（`start-studio-frontend.cmd` 等价命令）：

```bat
cd /d D:\CordysStudio\frontend
set PATH=D:\nodejs;D:\pnpm-home;%PATH%
pnpm --filter @cordys/web dev
```

- 访问地址：`http://localhost:5173`（Vite 代理 `/front` → `http://127.0.0.1:8081`）；直接访问 8081 在开发构建下没有前端静态资源。
- 若在自动化/沙箱终端里启动 Vite，需要清掉 `NODE_OPTIONS` 等注入变量（见 `baseline.md` 第 5 节 #5）；普通终端无需处理。
- 两个脚本中的口令不出现，真实配置全部在 `conf/cordys-crm.properties`。

## 6. 脱敏复查与持久化核对

```powershell
# 进程/端口
netstat -ano | findstr ":8081 :5173"

# 隔离库数据（只读）
mysql -uroot -p -e "select count(*) from \`cordys-studio\`.customer where name like '%W01.3%';"
mysql -uroot -p -e "select id,resource_id,name,size from \`cordys-studio\`.sys_attachment;"

# 旧库未混入测试数据
mysql -uroot -p -e "select count(*) from \`cordys-crm\`.customer where name like '%W01.3%';"

# 落盘文件与下载一致性
Get-FileHash D:\cordys-studio-data\files\100001\pic\<客户id>\<附件id>\<文件名> -Algorithm SHA256
```

更完整的自动化复查脚本见本机 `D:\cordys-studio-data\w014_persist.py`（不提交）。

## 7. 测试命令

纯单测（跳过集成测试）：

```powershell
$env:TEMP='D:\temp'; $env:TMP='D:\temp'   # 必须：本地仓库在 D:，临时目录在 C: 会导致 Mockito agent 报 "different root"
mvn -B -ntp -f backend/pom.xml test -pl crm -Dtest=CsrfFilterTest -DfailIfNoTests=false
```

集成测试（`@Tag("integration")`，使用 Testcontainers 拉起 `mysql:8.0.46` 与 `redis:8.10.3-alpine`）：

```powershell
$env:TEMP='D:\temp'; $env:TMP='D:\temp'
mvn -B -ntp -f backend/pom.xml test -pl crm -Dtest=PageHelperCountSqlParserIntegrationTest -DfailIfNoTests=false
```

前置条件：Docker Desktop 已启动且引擎可用（`docker info` 正常），`mysql:8.0.46`、`redis:8.10.3-alpine`、`testcontainers/ryuk:0.14.0` 三个镜像已存在（`docker images` 可见）。

- 若在 WorkBuddy 等带文件沙箱的终端里操作，Docker Desktop 可能因无法改写 `~/.docker/daemon.json` 而报 `Access is denied`，此时请从开始菜单手动启动 Docker Desktop，不要在该终端内执行 `docker desktop restart`。
- 镜像拉取慢或被代理拦截时，可改用 `docker.m.daocloud.io/library/<镜像>` 拉取后 `docker tag` 回原名；本次 `mysql:8.0.46` 即通过宿主机下载各层并 `docker load` 导入（见 `baseline.md` 第 10.3 节）。

## 8. 敏感信息清单与注意事项

| 项 | 存放位置 | 是否入库 |
| --- | --- | --- |
| MySQL `root` 口令 | `D:\cordys-studio-data\conf\cordys-crm.properties`（本机） | 否 |
| 隔离库 `admin` 新口令 | 仅登录时使用，不写入任何文件 | 否 |
| Redis 口令 | 本机未启用 | 否 |
| GitHub PAT | 仅命令行临时使用，不写入 git 配置/远程 URL | 否 |
| 运行期 `X-AUTH-TOKEN` / `CSRF-TOKEN` | 冒烟脚本运行时内存/临时 json，不提交 | 否 |

注意事项：

1. 不要把 `D:\cordys-studio-data\conf\`、`w01*.py`、`*.json` 会话文件复制进仓库；如需分享配置，只分享本文模板。
2. 数据库备份（`mysqldump`）包含用户口令哈希，不属于可提交内容。
3. 若曾把 PAT 或口令粘贴到对话/日志中，应立即在对应平台撤销并更换。
4. 更换数据库口令后只需改仓库外配置文件并重启后端，无需改代码。
