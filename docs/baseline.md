# 基线记录（W01.1）

记录日期：2026-12-24

## 1. 上游来源与基线提交

| 项 | 值 |
| --- | --- |
| 上游仓库 | https://github.com/1Panel-dev/CordysCRM.git |
| 基线分支提交 | `9edc8ac0215e2bbf8f5d3f16b8702c07f1bb63af` |
| 提交时间 | 2026-12-23 15:34:27 +0800 |
| 提交说明 | fix: dismiss custom form name tooltips when the pointer leaves the menu item |
| 开发分支 | `feature/studio-delivery`（从基线提交创建） |
| 新开发副本 | `D:\CordysStudio`（日常开发只在此目录） |
| 原目录 | `D:\CordysCRM-main`（只读保留，本次未改动） |
| 历史获取状态 | 当前为**浅克隆**（仅基线提交）：`git fetch --unshallow` 经本机代理多次在 85% 左右中断（`early EOF`），暂未拿到更早历史。基线 SHA 已在此固定记录，不影响按该提交复现；网络条件好时在 `D:\CordysStudio` 执行 `git fetch --unshallow --tags` 即可补齐历史 |

## 2. 原目录来源核对

- `D:\CordysCRM-main` 没有 `.git`，无法直接给出提交号；文件时间集中在 2026-12-23 16:04（+08:00），判断为下载快照。
- 核对方法：把原目录除构建产物、IDE 目录以外的 **3475 个文件**按 Git blob 哈希逐个与上游 `9edc8ac` 的工作树比较（统一换行符）。
- 结果：除 1 个文件和 6 个本地生成文件外，其余文件与上游基线完全一致。基线可信，差异如下。

### 2.1 本地个人改动（1 处，仅原目录存在）

`frontend/packages/web/src/layout/components/layout-sider.vue`

```diff
   function getDropdownMenuProps(_: MenuOption | undefined, options: MenuOption[]) {
-    return options[0]?.key === AppRouteEnum.CUSTOM_FORM_INDEX ? { style: 'max-height: 70vh; overflow-y: auto' } : {};
+    // 空字符串等同于声明 scrollable 属性，只滚动列表，避免裁剪挂在菜单根节点的操作浮层。
+    return options[0]?.key === AppRouteEnum.CUSTOM_FORM_INDEX ? { scrollable: '', style: 'max-height: 70vh' } : {};
   }
```

说明：新开发副本 `D:\CordysStudio` 保持上游基线原样，未带入此改动；后续如果仍需要这个效果，再单独作为一个提交引入，不混入基线。

### 2.2 本地生成文件（未纳入基线）

| 文件 / 目录 | 来源 |
| --- | --- |
| `.flattened-pom.xml`、`backend/.flattened-pom.xml`、`backend/app/.flattened-pom.xml`、`backend/crm/.flattened-pom.xml`、`backend/framework/.flattened-pom.xml` | Maven flatten 插件构建生成（已在 `.gitignore`） |
| `frontend/pnpm-lock.yaml` | 本机 `pnpm install` 生成，上游未提交 |
| `backend/*/target/`、`frontend/node_modules/`、`frontend/packages/*/node_modules/` | 构建与依赖安装产物 |
| `.idea/`、`.workbuddy/` | 本机 IDE 与工具目录（`.idea` 已在 `.gitignore`） |
| `.idea/icon.svg`、`.idea/logo.svg` | 上游存在但本地缺失，属于被忽略的 IDE 文件，无影响 |

## 3. 实际工具版本（2026-12-24 本机）

| 工具 | 实际版本 | 项目要求 / 备注 |
| --- | --- | --- |
| JDK | Microsoft OpenJDK 21.0.13.1 (`D:\jdk21`) | 根 `pom.xml` 要求 Java 21 |
| Maven | Apache Maven 3.9.11 (`D:\maven\apache-maven-3.9.11`，本地仓库 `D:\maven\repository`) | 项目自带 wrapper 3.9.9 |
| Node.js | v22.23.4 (`D:\nodejs`，指向已有版本) | 根 `pom.xml` 声明 `node.version=v22.16.0`，实际用更新的 22.x |
| pnpm | 10.26.2 (`D:\pnpm-home`，store 在 `D:\pnpm-store`) | 根 `pom.xml` 声明 `pnpm.version=10.4.1` |
| Spring Boot | 4.1.2（根 `pom.xml`） | — |
| Docker | 29.8.2（Desktop 已装，守护进程本次未启动） | 仅集成测试（Testcontainers）需要 |
| Git | 2.55.0.windows.3 | 全局配置了已失效的 7897 代理，拉 GitHub 时用 `-c http.proxy=...` 覆盖 |
| MySQL | 8.0.33，本机 `127.0.0.1:3306` | 库 `cordys-crm`，utf8mb4 |
| Redis | 8.4.0，本机 `127.0.0.1:6379`，无密码 | — |

## 4. 本地运行配置（脱敏）

- 外部配置文件：`D:\opt\cordys\conf\cordys-crm.properties`（仓库外，不提交）。
  说明：`backend/app/src/main/resources/logback-spring.xml` 写死了 `<property file="/opt/cordys/conf/cordys-crm.properties" .../>`，Windows 上 `/opt/...` 解析为当前盘根目录，因此文件必须放在 `D:\opt\cordys\conf\` 下；后端启动时再用 `--spring.config.additional-location=file:D:/opt/cordys/conf/cordys-crm.properties` 注入。
- 主要配置键：
  - `spring.datasource.url=jdbc:mysql://127.0.0.1:3306/cordys-crm?...`、`spring.datasource.username`、`spring.datasource.password`（本机 MySQL 账号，密码只写在该外部文件里）
  - `spring.data.redis.host=127.0.0.1`、`spring.data.redis.port=6379`；**不写** `spring.data.redis.password`（见第 5 节）
  - `logging.file.path=D:/cordys-data/logs`
  - `cordys.crm.url=http://127.0.0.1:8081`、`spring.mvc.async.request-timeout=60000`
- 数据库：`cordys-crm` 由 Flyway 自动迁移建表并初始化默认组织与 `admin` 账号；默认口令首次登录后强制修改。
- 启动脚本（都是本机文件，不提交）：
  - 后端：`D:\cordys-data\start-backend.cmd`
  - 前端：`D:\cordys-data\start-frontend.cmd`（`pnpm --filter @cordys/web dev`，代理 `/front` → `http://127.0.0.1:8081`）
- 访问方式：开发模式用 Vite 地址 `http://localhost:5173`；后端 `http://127.0.0.1:8081` 在开发构建里不含前端静态资源，直接打开 `/login` 会是空白。

## 5. 已知失败与首个根因

| # | 现象与首个根因 | 处理 |
| --- | --- | --- |
| 1 | 启动报 `Logback configuration error ... Could not find properties file [/opt/cordys/conf/cordys-crm.properties]`：`logback-spring.xml` 写死该路径，`ignoreResourceNotFound` 在该版本未生效 | 在 `D:\opt\cordys\conf\` 放置配置文件 |
| 2 | 启动报 Redisson `ERR AUTH <password> called without any password configured`：配置中写了 `spring.data.redis.password=`（空串仍触发 AUTH） | 删掉该键，本机 Redis 无密码 |
| 3 | 首次访问 Vite 页面时多次出现 `optimized dependencies changed. reloading` 整页刷新，登录后短暂回到登录页 | Vite 首次按需预编译依赖，等编译完成后刷新一次即稳定；不是后端会话问题 |
| 4 | `pnpm install` 警告 `Ignored build scripts: esbuild...` | pnpm 10 默认策略；esbuild 平台二进制已由可选依赖安装，启动与登录均正常 |
| 5 | 在本工具会话中直接运行 `vite` 被沙箱的 `NODE_OPTIONS` safe-delete shim 拦截崩溃（清理 `.vite/deps_temp` 时） | 仅该沙箱会话的环境问题；普通终端无此问题，必要时清掉 `NODE_OPTIONS` 再启动 |
| 6 | 内存偏紧：整机 13.7 GB，前后端都启动后仅剩约 1.4 GB；Vite 常驻约 1.9 GB，Java 约 740 MB | 构建/测试时先关掉非必要程序，不同时跑多个构建 |
| 7 | 默认 `admin / CordysCRM` 只能登录一次，随后被强制改密；改密后默认口令失效 | 使用自己设置的新口令；忘记时重设 `sys_user.password`（MD5） |

## 6. 原版冒烟与验证状态

| 项目 | 状态 |
| --- | --- |
| 后端构建 `backend/app/target/app-main.jar`、启动 8081、Flyway 迁移 | 已通过（2026-12-24，原目录与 `D:\CordysStudio` 均已构建通过） |
| 前端依赖安装、Vite 启动 5173、`/front` 代理 | 已通过（原目录启动验证；`D:\CordysStudio` 依赖已安装，见第 8 节） |
| 登录（admin，经 `/front/login` 返回 100200） | 已通过 |
| 新建模拟客户、进入客户详情 | 已通过（W01.3） |
| 上传并重新打开普通附件 | 已通过（W01.3） |
| 重启后复查数据与附件 | 已通过（W01.4，见第 10 节） |
| 原版纯单测 / 已有集成测试 | 已通过（W01.4，见第 10 节） |
| 脱敏配置说明 | 见 `docs/local-setup.md` |

## 7. 复查命令

```powershell
# 只读核对原目录与上游基线差异（新副本在 D:\CordysStudio）
git -C D:\CordysStudio log -1
git -C D:\CordysStudio status --short
# 逐文件哈希对比（排除构建产物与 IDE 目录，统一换行符后比较）
```

## 8. W01.2 构建验证记录（2026-12-24，`D:/CordysStudio` 开发副本）

未修改任何源码，仅用本机工具链在开发副本里重跑一遍；结论：**基线可构建，不需要切换到其他上游版本**。

| 步骤 | 命令 | 结果 |
| --- | --- | --- |
| Maven 父工程 | `mvn -B -ntp install -N` | BUILD SUCCESS（6.9 s） |
| 后端全模块 | `mvn -B -ntp -f backend/pom.xml clean install -DskipTests -DskipAntRunForJenkins` | BUILD SUCCESS，耗时 4 分 19 秒；模块 `backend 31s / framework 53s / crm 2:31 / app 23s`；产出 `backend/app/target/app-main.jar` |
| 前端依赖 | `pnpm install`（Node v22.23.4 / pnpm 10.26.2，store `D:/pnpm-store`） | exit 0，耗时 6 分 52 秒；`frontend/node_modules` 及 `packages/{web,lib-shared,mobile}/node_modules` 已生成 |
| 前端工具自检 | `pnpm --filter @cordys/web exec vite --version` | `vite/7.3.8 win32-x64 node-v22.23.4`；`@esbuild/win32-x64` 二进制存在 |

备注：
- `pnpm install` 仍有 `Ignored build scripts: @parcel/watcher, core-js, esbuild, vue-demi, vue-echarts` 提示，这是 pnpm 10 的默认策略；esbuild 平台二进制由可选依赖 `@esbuild/win32-x64` 提供，实测 Vite 可正常执行，不阻塞（与原目录结论一致，见第 5 节 #4）。
- 构建命令带 `-DskipTests -DskipAntRunForJenkins`，W01.4 再单独跑单测与集成测试。
- 构建耗时主要花在编译与依赖链接，本地 Maven 仓库 `D:/maven/repository`、pnpm store `D:/pnpm-store` 均复用，未重复下载大体积依赖。

## 9. W01.3 隔离环境启动与冒烟记录（2026-12-24）

目标：用**独立数据库 + 独立文件目录**启动原版后端与 Web，完成「登录 → 新建模拟客户 → 查看详情 → 上传并重新打开普通附件」。

| 组件 | 隔离配置（均未与 `cordys-crm` 库混用） |
| --- | --- |
| MySQL 库 | 新建 `cordys-studio`（utf8mb4 / utf8mb4_general_ci），Flyway 自动迁移 169 张表并初始化 `admin` 账号 |
| 后端配置 | `D:/cordys-studio-data/conf/cordys-crm.properties`（数据源指向 `cordys-studio`，Redis 127.0.0.1:6379 无密码，`logging.file.path=D:/cordys-studio-data/logs`） |
| 数据目录 | `D:/cordys-studio-data/`（`conf/`、`logs/`、`files/`） |
| 附件目录 | 后端附件根目录在 `DefaultRepositoryDir.DEFAULT_DIR` 写死为 `/opt/cordys/data/files`（Windows 下解析为当前盘 `D:/opt/cordys/data/files`），通过目录联接 `D:/opt/cordys/data/files` → `D:/cordys-studio-data/files` 指向隔离目录 |
| 启动 | `java -Xmx768m -Dfile.encoding=UTF-8 -jar backend/app/target/app-main.jar --spring.config.additional-location=file:D:/cordys-studio-data/conf/cordys-crm.properties`；Web：`D:/CordysStudio/frontend` 下 `pnpm --filter @cordys/web dev`（代理 `/front` → 127.0.0.1:8081） |

冒烟步骤与结果（均走 Web 代理 `http://127.0.0.1:5173/front`，带 `X-AUTH-TOKEN` / `CSRF-TOKEN` / `Organization-Id` 请求头）：

1. 登录：`admin` + 初始口令（经 RSA 加密提交）返回 `100200`，`defaultPwd=true`；此时业务接口返回 403（强制改密门禁）。
2. 首次改密：`POST /personal/center/info/reset`（原密码 + 新密码）返回 `100200`；用新口令重新登录 `defaultPwd=false`。（新口令只记录在本机，不入库/不写文档）
3. 表单配置：原版默认客户表单 12 个字段中**没有**附件字段；用产品自带表单设计接口 `GET /module/form/config/customer` → 追加一个 `ATTACHMENT` 字段（id `536478085701181599`，名称「附件」）→ `POST /module/form/save`，`/account/module/form` 返回 13 个字段且包含该字段。
4. 上传临时附件：`POST /attachment/upload/temp`（multipart `files`，文件 `w013-sample-attachment.txt`）返回临时 id。
5. 新建模拟客户：`POST /account/add`，`name=青禾摄影工作室（W01.3 模拟客户）`，`moduleFields=[{fieldId:附件字段, fieldValue:[临时id]}]` 成功（客户 id `536482835935010816`）。
6. 查看详情：`GET /account/get/{id}` 返回客户名与附件字段值 `["536482827345076225"]`；`POST /account/page` 列表 1 条。
7. 重新打开附件：`GET /attachment/download/{附件id}` 返回 200，`Content-Disposition` 含原文件名，下载内容 92 字节，与源文件 SHA-256 一致；`GET /attachment/preview/{附件id}` 也返回 200。
8. 落盘与隔离核对：`sys_attachment` 1 行（`resource_id=536482835935010816`），文件位于 `D:/cordys-studio-data/files/100001/pic/<客户id>/<附件id>/w013-sample-attachment.txt`；`cordys-crm` 旧库中 W01.3 客户数 0、附件表 0 条，确认未混用。

备注：
- 附件保存在 `files/<组织id>/pic/<资源id>/<附件id>/<文件名>`，临时上传文件同时留在 `files/tmp/<附件id>/`（测试数据，后续 W01.4 重启复查时一并核对）。
- 接口调用只用于冒烟核对，未改动任何源码。

## 10. W01.4 重启复查、原版单测/集成测试与脱敏配置说明（2026-12-25）

开发副本：`D:/CordysStudio`（HEAD `17b9cfd` + 本次文档变更）。隔离环境：库 `cordys-studio`、数据目录 `D:/cordys-studio-data/`，配置见 `D:/cordys-studio-data/conf/cordys-crm.properties`（仓库外，不提交）。

### 10.1 重启后端/前端后的持久化复查

停止并重新启动隔离环境后端（8081）与 Web（5173）后，用**新会话重新登录**（新 `X-AUTH-TOKEN`），走 Web 代理 `http://127.0.0.1:5173/front` 复查：

| 复查项 | 结果 |
| --- | --- |
| 客户详情 `GET /account/get/536482835935010816` | 200，`code=100200`，名称仍为「青禾摄影工作室（W01.3 模拟客户）」，附件字段值仍为 `["536482827345076225"]` |
| 客户列表 `POST /account/page` | `total=1`，包含该客户 |
| 客户表单 `GET /account/module/form` | 13 个字段，仍包含附件字段 `536478085701181599` |
| 附件下载 `GET /attachment/download/536482827345076225` | 200，92 字节，`Content-Disposition` 为 `attachment; filename*=UTF-8''w013-sample-attachment.txt`，SHA-256 与源文件一致（`8204a1f3…db07d1`） |
| 附件预览 `GET /attachment/preview/536482827345076225` | 200，92 字节 |
| 数据库 `cordys-studio` | `customer` 1 行、`sys_attachment` 1 行（`resource_id=536482835935010816`，`name=w013-sample-attachment.txt`，`size=92`） |
| 磁盘落盘 | `D:/cordys-studio-data/files/100001/pic/536482835935010816/536482827345076225/w013-sample-attachment.txt` 仍在，SHA-256 一致 |
| 旧库隔离 `cordys-crm` | W01.3 客户数 0、`sys_attachment` 0 行，未被污染 |

结论：**数据在 MySQL、附件文件在 `D:/cordys-studio-data/files/`，重启后均持久化且可正常读取**。复查脚本：`D:/cordys-studio-data/w014_persist.py`（本机脚本，不提交）。

### 10.2 原版纯单测（TEMP 指向 D 盘后全部通过）

先踩到一个环境坑：本机 Maven 本地仓库在 `D:`、临时目录默认在 `C:`，Mockito 5.24 的 Byte Buddy agent 在 `appendToClassLoaderSearch` 时报 `'other' has different root`（表现为 `Could not initialize plugin: interface org.mockito.plugins.MockMaker`，`KMeansTest`、`CsrfFilterTest` 等所有用到 Mockito 的单测都会失败）。这不是源码问题：把 `TEMP`/`TMP` 指到 `D:\temp` 后全部通过（已在 `docs/local-setup.md` 第 7 节记为执行前置条件）。

执行命令（均在 `D:/CordysStudio`，先 `set TEMP=D:\temp` 与 `set TMP=D:\temp`）：

```text
mvn -B -ntp -f backend/pom.xml test -pl framework,app -Dtest=KMeansTest,LogisticRegressionTest,EasyExcelExporterTest,WebpImageIoTest
mvn -B -ntp -f backend/pom.xml test -pl crm -Dtest=FormulaEngineTest,FormulaResolverTest,CsrfFilterTest,SSRFValidatorTest,NumberResolverTest,ResourcePermissionServiceTest,PageHelperCountSqlParserTest,ClueUniqueSqlRenderTest,AuthenticationSecurityTest,ExcelCompatibilityTest,SerialNumGeneratorTest,MessagePublisherTest
```

| 模块 | 测试类 | 用例数 | 结果 |
| --- | --- | --- | --- |
| framework | KMeansTest / LogisticRegressionTest / EasyExcelExporterTest | 2 / 6 / 2 | 通过 |
| app | WebpImageIoTest | 1 | 通过 |
| crm | FormulaEngineTest(20)、FormulaResolverTest(2)、PageHelperCountSqlParserTest(1)、ClueUniqueSqlRenderTest(15)、ResourcePermissionServiceTest(86)、MessagePublisherTest(3)、NumberResolverTest(6)、AuthenticationSecurityTest(22)、CsrfFilterTest(17)、SSRFValidatorTest(17)、SerialNumGeneratorTest(45)、ExcelCompatibilityTest(1) | 235 | 通过 |

合计 **16 个测试类、246 个用例，0 失败 0 错误**（framework+app 11 个，crm 235 个）。说明：`MessagePublisherTest`、`SerialNumGeneratorTest` 输出中的 `ERROR` 日志是测试故意模拟异常场景的日志，不影响断言结果。

### 10.3 已有集成测试（Docker Desktop + Testcontainers）

用例：`cn.cordys.common.handler.PageHelperCountSqlParserIntegrationTest`（`@Tag("integration")`，`@SpringBootTest`，用真实 MySQL 校验分页 count SQL 改写结果）。

```text
mvn -B -ntp -f backend/pom.xml test -pl crm -Dtest=PageHelperCountSqlParserIntegrationTest -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false
```

（同样需要先把 `TEMP`/`TMP` 设为 `D:\temp`。）

结果：`Tests run: 6, Failures: 0, Errors: 0, Skipped: 0`，`BUILD SUCCESS`，总耗时 1 分 46 秒（其中测试类 89 秒：启动 2 个容器 + Flyway 迁移 + Spring 上下文）。测试结束 MySQL/Redis 容器已自动清理，仅遗留一个 Ryuk 清理容器（已手动 `docker rm -f` 移除）。

过程记录（环境层面，非代码问题）：

1. **Docker Desktop 必须由用户在正常会话中手动启动**：本工具会话的沙箱会拒绝 `com.docker.backend.exe` 改写 `C:\Users\李舒豪\.docker\daemon.json` / `config.json`，从会话内启动或执行 `docker desktop restart` 都会弹出 `An unexpected error occurred ... Access is denied`。用户手动启动后引擎正常（Docker 29.8.2，linux 引擎）。
2. **镜像拉取**：Docker Desktop 经系统代理（Clash 7890）访问配置的镜像源 `docker.1panel.live` 会 403/卡住，大层（mysql `49ec2dab…` 129MB）多次出现 `locked for ...` 或长时间无进度。解决：
   - `redis:8.10.3-alpine`、`testcontainers/ryuk:0.14.0` 通过 `docker.m.daocloud.io` 拉取后 `docker tag` 回原名；
   - `mysql:8.0.46` 改为**宿主机直接下载**（`https://docker.m.daocloud.io/v2/library/mysql/blobs/...`，约 6.8MB/s，40 秒下完 11 层共 233.6MB）按 `manifest.json` 组装成 docker-load 包，`docker load -i D:/temp/mysql-8.0.46-dockerload.tar` 导入，镜像显示为 `mysql:8.0.46`（1.09GB）。
3. 重跑集成测试前需保证 `mysql:8.0.46`、`redis:8.10.3-alpine`、`testcontainers/ryuk:0.14.0` 三个镜像都已存在（Testcontainers 2.0.5 的 Ryuk 默认镜像为 `testcontainers/ryuk:0.14.0`）。

### 10.4 脱敏配置说明

新增 `docs/local-setup.md`，内容包括：配置放仓库外的原则、目录结构、脱敏配置模板（口令用 `<MYSQL_PASSWORD>` 等占位符）、配置键说明表、硬编码路径与目录联接处理、建库与初始化、启动方式、持久化核对命令、单测/集成测试命令、敏感信息清单与注意事项。

敏感信息核对：仓库内未新增任何真实口令、PAT、`admin` 口令或会话 token；`D:/cordys-studio-data/conf/`、`w01*.py`/`w014_persist.py` 等本机文件仍位于仓库外，未纳入版本控制。

## 11. W02 文档产出（2026-12-25）

| 产出 | 文件 | 内容 |
| --- | --- | --- |
| W02.1 + W02.4 需求 | `docs/requirements.md` | 正式版需求规格：来源声明（个人模拟需求 + Proofly 公开参考）、45 条 FR、角色权限矩阵、状态机与三种编号、8 张表数据模型、11 个接口草案与错误分层、提交/验收事务与幂等协议、3 个页面 + 18 步角色走查、T01–T18 预期、决策与已知限制、Proofly R1–R13 / 加强 E1–E9 对照 |
| W02.2 代码追踪 | `docs/code-trace.md` | 客户领取、客户详情标签、附件上传下载三条请求图（Mermaid），逐条标注权限/事务/文件/SQL 边界，以及对交付模块的 8 条结论 |
| W02.3 复用分析 | `docs/reuse-analysis.md` | 现有项目/审批/附件快照/操作日志/权限标签盘点、复用点与不足、交付模块与审批边界、D1–D8 备选方案取舍、8 项风险 |
| W02.4 界面草图 | `docs/ui-wireframes.html` | 客户详情「项目交付」标签（成员视角 / 丁空态）、项目详情、提交抽屉、内部验收抽屉、旧页面 409 与结果待确认态、18 步角色走查 |

> 说明：本阶段只做需求与设计，未改动任何业务源码或迁移脚本；W03.1 起按 `docs/requirements.md` 实施。

## 12. W03.1 迁移序号核对、交付基础表与权限标识（2026-12-25）

### 12.1 未占用序号核对

| 项 | 结果 |
| --- | --- |
| 迁移目录 | 只有 `backend/crm/src/main/resources/migration`；最新目录 `1.10.2`，最新脚本 `1.10.2/dml/V1.10.2_2_1__data.sql` |
| 已有样例库 `cordys-studio` | `cordys_crm_version` 最新 `1.10.2.2.1`，无 `1.10.3`、无 `delivery_*` 表 |
| 原版库 `cordys-crm` | 最新 `1.10.2.2.1`，本阶段未启动/未迁移 |
| 代码与目录搜索 | 无 `1.10.3` 占用 |
| 选定结果 | `1.10.3.1`（DDL）+ `1.10.3.2`（权限 DML）；下一可用序号 `1.10.4`（留给 W04.1） |

### 12.2 变更文件

| 文件 | 变更 |
| --- | --- |
| `backend/crm/src/main/resources/migration/1.10.3/ddl/V1.10.3_1__delivery_init.sql` | 新增 `delivery_project`、`delivery_member`、`delivery_milestone` 及索引；沿用 `VARCHAR(32)` 主键/组织、`BIGINT` 毫秒时间、`create_time/create_user/update_time/update_user`、`utf8mb4_general_ci`，不建物理外键 |
| `backend/crm/src/main/resources/migration/1.10.3/dml/V1.10.3_2__delivery_permission.sql` | `org_admin`、`sales_manager`、`sales_staff` 各授予 `DELIVERY:READ/ADD/UPDATE/SUBMIT/REVIEW`（15 行 `sys_role_permission`） |
| `backend/crm/src/main/resources/permission.json` | 末尾新增 `DELIVERY` → `DELIVERY_PROJECT` 权限组及 5 个权限定义（显式文案键） |
| `backend/crm/src/main/resources/i18n/cordys-crm_zh_CN.properties` / `cordys-crm_en_US.properties` | 各新增 7 个 `permission.delivery*` 键 |
| `backend/crm/src/main/java/cn/cordys/common/constants/PermissionConstants.java` | 新增 `DELIVERY_READ/ADD/UPDATE/SUBMIT/REVIEW` 常量 |
| `docs/data-model.md` | 新增：三张表定义、索引与设计稿差异、权限标识与默认授权、升级验证结果 |
| `docs/requirements.md` | §6.1 两行同步说明未建冗余 `idx_org_project` |

> 本阶段未改动任何 Java 业务代码（仅权限常量），未建 Controller/Service/前端页面；这些在 W03.2–W03.3 实施。三张表的字段类型与长度（项目名/里程碑标题 `VARCHAR(100)`、标准 `TEXT`、状态/角色 `VARCHAR`）作为 W03.2 DTO 校验与 `docs/data-model.md` 的依据。

### 12.3 构建与两库升级验证

构建：`TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl app -am install -DskipTests -DskipAntRunForJenkins`（BUILD SUCCESS，2 分 15 秒，`backend/app/target/app-main.jar` 重新生成）。

| 场景 | 执行 | 结果 |
| --- | --- | --- |
| 已有样例库 `cordys-studio` | 以 `D:/cordys-studio-data/conf/cordys-crm.properties` 启动新 jar（8081） | Flyway 日志：`Migrating schema cordys-studio to version "1.10.3.1 - delivery init"` → `"1.10.3.2 - delivery permission"` → `Successfully applied 2 migrations … now at version v1.10.3.2 (0.121s)`；表数 172（原 169 + 3）；三表索引与唯一键齐全；`org_admin/sales_manager/sales_staff` 各 5 条 `DELIVERY:*`；`cordys_crm_version` 最新两条为 `1.10.3.2`、`1.10.3.1` |
| 样例库原有数据 | 重启后 admin 登录调用接口 | `GET /account/get/536482835935010816` 200 且仍为「青禾摄影工作室（W01.3 模拟客户）」；`GET /attachment/download/536482827345076225` 200、92 字节、SHA-256 前缀 `8204a1f3aedbd701` 与源文件一致；`sys_attachment` 行仍在 |
| 全新空库 `cordys-studio-empty-w031`（临时库） | 建库 utf8mb4 → 临时配置 `--server.port=8082` 启动新 jar | Flyway `Successfully applied 171 migrations … now at version v1.10.3.2 (8.629s)`；表数 172；3 个内置角色各 5 条 `DELIVERY:*`；端口 8082 正常监听；验证后停止进程、删除临时库与临时配置（日志保留 `D:/cordys-studio-data/logs/backend-empty-w031.log`） |
| 权限接口 | admin 登录后 `GET /role/permission/setting`、`GET /role/get/org_admin` | 一级组 14 个，新组 `DELIVERY` 名称「项目交付」；5 个权限中文名正确；`org_admin` 下 `DELIVERY` 组及 5 个权限均 `enable=true` |
| 原版库 `cordys-crm` | 未启动、未迁移 | 保持 `1.10.2.2.1`、169 张表，无 `delivery_*` |

### 12.4 当前运行状态

- 隔离环境后端 8081 使用新 jar 运行在 `cordys-studio`（已升级至 `1.10.3.2`）；前端 5173 本阶段未启动。
- 已确认默认授权决策：内置三角色均授予 5 个权限位（`sales_staff` 含 `REVIEW`，用于演示中丙以销售角色担任验收人）；真正能否验收仍由项目 `REVIEWER`、禁止自验与状态/锁版本校验把关。
- 下一步 W03.2：在 `crm/delivery` 实现创建项目、添加成员、添加里程碑、按客户查询项目，并补组织/客户可读校验。
