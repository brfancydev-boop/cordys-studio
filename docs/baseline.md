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

## 13. W03.2 交付项目、成员、里程碑接口与按客户查询（2026-12-28）

### 13.1 落地接口

| 方法/路径 | 权限 | 行为与校验 | 返回 |
| --- | --- | --- | --- |
| `POST /delivery/project/add` | `DELIVERY:ADD` | 客户必须同组织且当前用户可读（复用上游 `ResourcePermissionService.checkResourcePermission(CUSTOMER_MANAGEMENT_READ, ...)`）、非公海；项目名去空白后 1–100 字符；`owner_id` 固定为会话用户，组织取当前组织；请求体伪造的 `ownerId/organizationId` 被忽略 | `{id, customerId, name, ownerId, status:"ACTIVE", lockVersion:0}` |
| `POST /delivery/project/page` | `DELIVERY:READ` | 客户必须可读；先校验再分页；SQL 内限定 `owner_id = 当前用户 OR EXISTS(delivery_member 当前用户)`，非成员得到 `total=0` 空列表；支持 `keyword` 名称模糊匹配；按 `update_time desc, id desc` 稳定排序；`milestoneTotal`/`acceptedCount` 子查询计数，负责人名批量补齐 | `PageUtils` 的 `Pager<List<DeliveryProjectListResponse>>`（`current/pageSize/list/total`） |
| `POST /delivery/project/members` | `DELIVERY:UPDATE` | 负责人 + 项目 ACTIVE + `expectedVersion` 匹配 + 客户当前可读；成员角色仅 `DELIVERER/REVIEWER`，拒绝 `OWNER` 与重复用户、拒绝 `owner_id`；目标用户须属于当前组织且当前对客户可读；存在 `IN_REVIEW` 里程碑时至少保留一名 `REVIEWER`；全量替换成员并 `lock_version + 1` | `{projectId, lockVersion, members:[{userId, userName, role}]}` |
| `POST /delivery/milestone/add` | `DELIVERY:UPDATE` | 负责人 + 项目 ACTIVE + 客户可读；标题去空白 1–100、验收标准去空白 1–2000；初始 `status=OPEN`、`revision_no=0`、`lock_version=0`、版本 ID 列为 `NULL` | `{id, projectId, title, criteria, status, revisionNo, lockVersion}` |

说明：W03.2 未实现里程碑编辑/归档/提交/验收接口（按执行手册留给后续周次）；项目行锁已按统一锁序先行，W04/W05 可直接复用。

### 13.2 变更文件

| 文件 | 变更 |
| --- | --- |
| `backend/framework/.../CrmHttpResultCode.java` | 新增 `CONFLICT(100409, "http_result_conflict")`，后三位映射 HTTP 409；`REQUEST_CONFLICT(101409)` 留待 W05 幂等实现 |
| `backend/crm/.../i18n/cordys-crm_zh_CN.properties` / `cordys-crm_en_US.properties` | 各新增 24 个键：`http_result_conflict`、`delivery.resource.invisible`、`delivery.action.forbidden`、`delivery.customer.in_pool`、2 个 `delivery.conflict.*` 与 19 个 `delivery.param.*`；错误详情通过 `messageDetail` 返回，前端 `lib-shared` 现有逻辑直接展示 |
| `backend/crm/.../crm/delivery/constants/` | `DeliveryConstants`（名称/标题 100、标准 2000 限额）、`DeliveryProjectStatus`、`DeliveryMemberRole`、`DeliveryMilestoneStatus`、`DeliveryErrors`（统一 `VALIDATE_FAILED/FORBIDDEN/CONFLICT` 与国际化键） |
| `backend/crm/.../crm/delivery/domain/` | `DeliveryProject`、`DeliveryMember`、`DeliveryMilestone`（继承 `BaseModel`，含 `organizationId`） |
| `backend/crm/.../crm/delivery/dto/request/` | `DeliveryProjectAddRequest`、`DeliveryProjectPageRequest`（继承 `BasePageRequest`）、`DeliveryMemberItemRequest`、`DeliveryMemberSaveRequest`、`DeliveryMilestoneAddRequest` |
| `backend/crm/.../crm/delivery/dto/response/` | `DeliveryProjectAddResponse`、`DeliveryProjectListResponse`、`DeliveryMemberResponse`、`DeliveryMemberSaveResponse`、`DeliveryMilestoneAddResponse` |
| `backend/crm/.../crm/delivery/mapper/` | `ExtDeliveryProjectMapper` + `.xml`（成员范围分页、`SELECT ... FOR UPDATE`、带 ACTIVE/`lock_version` 条件的 `increaseLockVersion`）、`ExtDeliveryMemberMapper` + `.xml`（`countMember`、`deleteByProject`） |
| `backend/crm/.../crm/delivery/service/` | `DeliveryAccessService`（客户可读、公海拒绝、目标成员可读/同组织、项目可见性与负责人判定）、`DeliveryProjectService`（创建、分页、成员替换）、`DeliveryMilestoneService`（新增里程碑） |
| `backend/crm/.../crm/delivery/controller/` | `DeliveryProjectController`（`/delivery/project/{page,add,members}`）、`DeliveryMilestoneController`（`/delivery/milestone/add`），操作人与组织只取 `SessionUtils`/`OrganizationContext` |
| `backend/crm/src/test/java/cn/cordys/crm/delivery/service/` | `DeliveryAccessServiceTest`（11 例）、`DeliveryProjectServiceTest`（18 例）、`DeliveryMilestoneServiceTest`（5 例），纯 Mockito 单测，共 34 例 |
| `docs/data-model.md` | 新增 §7「W03.2 服务层落地约定」；`docs/requirements.md` §7.1/§7.2 分页参数对齐 `current/pageSize` |

### 13.3 关键实现决定

1. **负责人绑定**：`addProject` 只用 `SessionUtils.getUserId()` 写入 `owner_id` 与审计字段，请求 DTO 不含负责人/组织字段，从输入层杜绝伪造。
2. **客户可读复用上游**：`DeliveryAccessService.requireReadableCustomer` 先按组织取客户，再调用 `ResourcePermissionService.checkResourcePermission(CUSTOMER_MANAGEMENT_READ, customerId, CUSTOMER, userId, orgId)`；任何上游拒绝（数据范围、协作、审批状态、权限位）都被转换为 `403 delivery.resource.invisible`，不泄漏存在性。公海判断在可读之后，返回 `403 delivery.customer.in_pool`。
3. **目标成员可读性**：`isCustomerReadableForUser` 对管理员放行，其余按「客户读权限位 + 数据范围 `DataScopeService.hasDataPermission`」或「`CustomerCollaborationService.hasCollaboration`」判定；同组织由 `DataScopeService.getOrganizationUser` 校验。审批状态对目标成员的逐人限制未单独复刻（操作者侧已由上游完整校验），记录为 W07 复查点。
4. **锁序与并发**：成员替换与里程碑新增均为 `@Transactional(rollbackFor=Exception.class, isolation=READ_COMMITTED)`；先 `SELECT ... FOR UPDATE` 锁 `delivery_project`，再做权限/客户/状态/`expectedVersion`/成员校验，随后条件更新 `lock_version = lock_version + 1`（必须影响 1 行），成员替换再「删旧插新」。条件更新失败与唯一键冲突由事务回滚兜底。归档后写操作返回 `409 delivery.conflict.project_closed`，版本过期返回 `409 delivery.conflict.version_stale`。
5. **成员全量替换为「先删后插」**：同一用户同一项目仍由 `uk_org_project_user` 兜底；预校验重复用户，避免依赖唯一键报错；空清单在无待审里程碑时允许。W04.1 补 `delivery_event` 后将在同一事务内按变更前后差集写 `MEMBER_ADDED/MEMBER_REMOVED/MEMBER_ROLE_CHANGED` 事件。
6. **事件暂缓**：W03.2 按手册只写三张基础表；`delivery_event` 在 W04.1 建立，`PROJECT_CREATED`、成员事件与里程碑事件将在 W04.1 接入时补齐（创建/成员写入点已集中在 `DeliveryProjectService`，便于加事件）。
7. **分页返回**：沿用上游 `PageHelper + PageUtils.setPageInfo`，请求体沿用 `BasePageRequest.current/pageSize`（需求草案的 `pageNo` 在实现时对齐仓库约定）。

### 13.4 验证记录

- 新增单测：`TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -Dtest='DeliveryAccessServiceTest,DeliveryProjectServiceTest,DeliveryMilestoneServiceTest' -Dsurefire.failIfNoSpecifiedTests=false` → 34 例全部通过（0 失败/错误/跳过）。
- 全量非集成单测：`TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -DexcludedGroups=integration -DskipAntRunForJenkins` → `Tests run: 2365, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 重新构建 `app-main.jar`（`-pl app -am install -DskipTests`）并以 `D:/cordys-studio-data/conf/cordys-crm.properties` 在 8081 重启；未触发新迁移（库仍为 `1.10.3.2`）。
- 8081 直连冒烟（临时测试用户经 SQL 夹具创建，完成后已全部清理；密码沿用隔离库 admin 已改口令，不写入仓库）：
  - 管理员（会话用户）创建项目成功：`id=539221057974870019`，`ownerId=admin`、`status=ACTIVE`、`lockVersion=0`；请求体伪造 `ownerId/organizationId` 被忽略。
  - 负责人分页 `total=1`、`ownerName=Administrator`、`milestoneTotal=0`；非成员分页 `total=0`、`list=[]`；加入成员后交付成员分页 `total=1`、`milestoneTotal=1`；关键字未命中 `total=0`。
  - 新增里程碑成功：`id=539221057974870020`，`status=OPEN`、`revisionNo=0`、`lockVersion=0`，title/criteria 已去首尾空白；数据库 `current_revision_id/accepted_revision_id` 为 `NULL`。
  - 成员全量替换：`expectedVersion=0` 成功返回 `lockVersion=1` 与 2 名成员（交付成员乙/验收人丙）；再次以 `expectedVersion=1` 替换为 1 名成员返回 `lockVersion=2`，库中成员行数为 1（删旧插新生效）。
  - 负例：非负责人成员调用成员接口 `403 delivery.action.forbidden`；非成员调用成员/里程碑接口 `403 delivery.resource.invisible`；过期 `expectedVersion` `409 delivery.conflict.version_stale`；成员含负责人 `400 delivery.param.member_is_owner`；`role=OWNER` `400 delivery.param.member_role_invalid`；未知客户建项目 `403 delivery.resource.invisible`。
  - 数据库核对：`delivery_project` 名称为去空白后的「W03.2 烟测项目」，`lock_version=2`；`delivery_member` 一行 `DELIVERER`；`delivery_milestone` 一行 `OPEN/0/0`，审计列与组织均正确。
- 清理：删除烟测项目/成员/里程碑与 3 个临时用户及其 `sys_user_role/sys_organization_user` 行；`delivery_project/delivery_member/delivery_milestone` 均回到 0 行；W01.3 客户与普通附件未受影响；原版库 `cordys-crm` 未启动、未改动。

### 13.5 当前运行状态与下一步

- 隔离后端 8081 运行 W03.2 新 jar（库 `cordys-studio`，Flyway `1.10.3.2`）；冒烟夹具与烟测业务数据已清理；前端 5173 未启动。
- 下一步 W03.3：在客户详情抽屉接入最简「项目交付」标签，调用 `/delivery/project/page` 与 `/delivery/project/add`，新建项目后刷新可重新读出；非成员看到空态。
- 后续：W03.4 补创建/查询/权限负例集成测试与 `docs/data-model.md` 定稿、首张前后端联调截图；W04.1 从迁移序号 `1.10.4` 起建 `delivery_event` 等 5 表，并回补 W03.2 创建/成员/里程碑事件。

## 14. W03.3 客户详情「项目交付」标签与新建项目联调（2026-12-28）

### 14.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 内置详情标签 | `InternalDetailTab` 新增 `CUSTOMER_DELIVERY(FormKey.CUSTOMER, "module.form.detail_tab.delivery", null, null)`；后端中英文 i18n 各新增 `module.form.detail_tab.delivery=项目交付 / Project Delivery`，无关联表单，不参与关联数据权限推导 |
| 存量组织配置兼容 | `DataInitService` 新增一次性初始化键 `init.delivery.detail.tab`，复用 `moduleFormService::initInternalDetailTabs` 把缺失的 `CUSTOMER_DELIVERY` 补写进 `sys_module_form_blob.prop.detailTabs`（库内保存国际化键，读取时由 `resolveDetailTab` 解析为当前语言）；不修改已发布 SQL 迁移，保留已有改名/启停 |
| 共享 API | `lib-shared/api/requrls/delivery.ts`（`/delivery/project/page`、`/delivery/project/add`）、`models/delivery/index.ts`、`api/modules/delivery.ts`；`web/src/api/modules/index.ts` 导出 `getDeliveryProjectPage`、`addDeliveryProject` |
| 交付标签组件 | 新增 `views/customer/components/delivery/index.vue` 与同名 `locale/zh-CN.ts`、`locale/en-US.ts`：`CrmCard + CrmTable + useTable` 展示「共 N 个项目」、项目名称、负责人、已通过 / 里程碑总数、状态（进行中/已归档）、更新时间；含加载失败重试、空态「暂无交付项目」 |
| 新建项目 | 有 `DELIVERY:ADD` 且非只读时显示「新建项目」；`CrmModal + n-form` 输入项目名称，前端去空白校验 1–100 字符并限制 `maxlength=100`；成功提示后关闭弹窗、回到第 1 页重新调用 `/delivery/project/page`，不本地拼接列表 |
| 客户详情接入 | `customerOverviewDrawer.vue` 静态标签表在「订单」后、「变更记录」前新增 `delivery`（`internalKey: CUSTOMER_DELIVERY`、权限 `DELIVERY:READ`、默认文案 `delivery.tab`）；内容区以 `:key="props.sourceId"` 挂载，切换客户重建实例并重新查询；只读（审批只读或协作全部只读）时隐藏新建按钮 |
| 非成员隔离 | 页面只展示接口返回值；非成员调用 `/delivery/project/page` 得到 `total=0/list=[]`，界面为「共 0 个项目 / 暂无交付项目」，不渲染任何项目名称或真实数量 |

### 14.2 验证记录

- 后端全量非集成单测：`TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -DexcludedGroups=integration -DskipAntRunForJenkins` → `Tests run: 2365, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（含 `ModuleFormServiceTest`、`ClueTransitionDetailTabTest`、`RelatedResourcePermissionServiceTest`、`CustomerDetailTabPermissionTest` 等详情标签相关用例）。
- 详情标签初始化核对：重启隔离后端后 `sys_parameter` 出现 `init.delivery.detail.tab=done`；`sys_module_form_blob` 的 CUSTOMER 配置末项为 `{internalKey: CUSTOMER_DELIVERY, name: module.form.detail_tab.delivery, enable: true}`；`GET /account/module/form` 返回的 `detailTabs` 共 11 项且名称解析为「项目交付」。
- 前端检查：`pnpm --filter @cordys/web type:check` 仅剩基线已有的 `customerOverviewDrawer.vue` TS2589（同一 `displayTabList` 表达式在修改前的 HEAD 也会报错，非本次引入）；本次新增/修改文件无类型错误。对修改文件执行 web 与 lib-shared 各自的 ESLint 配置均通过。
- Edge 无头（CDP，1600×1000）实测，前端 5173 + 隔离后端 8081：
  - 管理员登录 → 客户列表打开「青禾摄影工作室（W01.3 模拟客户）」→ 进入「项目交付」标签：空态「共 0 个项目 / 暂无交付项目」，顶部有「新建项目」。
  - 点击「新建项目」→ 弹窗输入「星河社团-招新海报」→ 创建成功提示，列表出现一行：项目名称「星河社团-招新海报」、负责人 Administrator、已通过/里程碑总数 `0 / 0`、状态「进行中」、更新时间 `2026-12-28 14:21:22`；数据库 `delivery_project` 存在 `id=539259618191261696, owner_id=admin, status=ACTIVE, lock_version=0`。
  - `Page.reload` 后重新打开同一客户与「项目交付」标签，仍从数据库读出该行（名称、负责人、`0 / 0`、进行中、更新时间一致）。
  - 临时非成员用户（`org_admin` 角色具备 `DELIVERY:READ/ADD`，但不在 `delivery_member` 且非负责人）登录打开同一客户「项目交付」：断言页面文本含「共 0 个项目」「暂无交付项目」且不含「星河社团-招新海报」。
- 截图存档：W03.4 已从 `D:/cordys-studio-data/screenshots/w033/` 复制到仓库 `docs/screenshots/w03/`（`w03_01_delivery_empty.png`、`w03_02_create_modal.png`、`w03_03_project_created.png`、`w03_04_after_reload.png`、`w03_05_nonmember_empty.png`），对应关系见 `docs/data-model.md` §10.3。
- 清理与运行状态：删除烟测项目 `539259618191261696` 及临时非成员用户与 `sys_user_role/sys_organization_user` 行；`delivery_project/delivery_member/delivery_milestone` 与临时用户均回到 0；W01.3 客户与普通附件未改动；原版 `cordys-crm` 库未启动、未改动。前端 5173 与无头 Edge 已停止；隔离后端 8081 运行 W03.3 jar，库仍为 Flyway `1.10.3.2`。

### 14.3 下一步

- W03.4：在 `crm/delivery` 补创建项目与按客户查询的集成测试（含非成员、公海客户、未知客户、权限位缺失等负例），整理迁移与标签初始化记录到 `docs/data-model.md`，并把本次联调截图正式纳入文档。
- W04.1 起从迁移序号 `1.10.4` 新增 `delivery_event` 等表，并在创建项目/成员/里程碑写点补写事件。

## 15. W03.4 交付项目集成测试、权限负例与数据模型定稿（2026-12-28）

### 15.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 集成测试类 | 新增 `backend/crm/src/test/java/cn/cordys/crm/delivery/controller/DeliveryProjectControllerTests.java`（继承 `BaseTest`，自动带 `integration` 标签），共 10 个用例，使用真实 MySQL `8.0.46` + Redis `8.10.3-alpine` 容器 |
| 创建与查询正向覆盖 | 创建项目返回与落库字段（会话负责人、组织、审计列、`ACTIVE`、`lock_version=0`、名称去空白）；按客户分页读出负责人名、里程碑总数/已通过数与更新时间；成员加入后可见；里程碑计数子查询；关键字去空白模糊查询与分页无重复 |
| 权限与参数负例 | 名称空白/缺失/101 字符、缺客户、`current=0`/`pageSize=0` → 400；未知客户、跨组织客户、无客户读权限 → 403 `delivery.resource.invisible`；公海客户 → 403 `delivery.customer.in_pool`；缺 `DELIVERY:ADD`/`DELIVERY:READ` → 403；伪造 `ownerId/organizationId/id` 被忽略；非成员客户可读时返回 `total=0` 且响应体不含项目 ID/名称 |
| 成员替换负例 | 非负责人成员 → 403 动作不允许；非成员 → 403 通用文案；过期 `expectedVersion` → 409；含负责人/重复用户/`OWNER` 角色/非组织用户 → 400 且成员与锁版本不变；合法替换与清空使锁版本 0→1→2→3，负责人不变 |
| 迁移与初始化断言 | 全新库断言 `delivery_project/delivery_member/delivery_milestone` 存在、`org_admin` 5 条 `DELIVERY:*` 权限、`sys_parameter` 存在 `init.delivery.detail.tab=done` |
| 测试数据隔离 | 每用例创建独立客户、项目、角色与用户（`data_scope=ALL`，按需授权并清缓存），`@AfterEach` 按 ID 清理成员、里程碑、项目、客户、用户/角色/权限并清权限缓存 |
| 数据模型文档 | `docs/data-model.md` 定稿：补充 W03.3 标签初始化数据变更（§8）、迁移与恢复步骤及只读核验 SQL（§9）、W03.4 集成测试与联调证据（§10），并更新 W04.1 后续约束 |
| 联调截图入仓 | 将 W03.3 的 5 张前后端联调截图复制到 `docs/screenshots/w03/`，在 `docs/data-model.md` §10.3 列出说明；`docs/baseline.md` §14 存档说明同步更新 |

> 本步未改动生产代码、迁移脚本或前端代码；仅新增集成测试、截图与文档。

### 15.2 验证记录

- Docker：Docker Desktop 29.8.2 已启动（linux 引擎），所需镜像 `mysql:8.0.46`、`redis:8.10.3-alpine`、`testcontainers/ryuk:0.14.0` 均已存在。
- 定向集成测试：
  `TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -Dtest=DeliveryProjectControllerTests -Dsurefire.failIfNoSpecifiedTests=false -DskipAntRunForJenkins`
  → `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（100.9s）。
  - 首次运行 9/10 通过，失败项为测试自身缺陷：同一测试角色被多个用户共享，导致「仅 `DELIVERY:READ`」用户同时拥有 `CUSTOMER_MANAGEMENT_READ` 而返回 200；改为每个测试用户独立角色后 10/10 通过。
- 全量非集成单测（复核无回归）：
  `TEMP=D:/temp TMP=D:/temp mvn -B -ntp -f backend/pom.xml -pl crm -am test -DexcludedGroups=integration -DskipAntRunForJenkins`
  → `Tests run: 2365, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 测试数据清理：集成测试容器为临时实例，用例 `@AfterEach` 按 ID 清理；未连接隔离演示库 `cordys-studio`，该库数据与 Flyway 版本 `1.10.3.2` 未变化；原版库 `cordys-crm` 未启动、未改动；隔离后端 8081 运行状态未改动。
- 文档检查：`git diff --check` 通过；截图文件位于 `docs/screenshots/w03/`（5 张，约 504KB）。

### 15.3 下一步

- W04.1：从迁移序号 `1.10.4` 新增版本、版本附件、决定、事件、请求回执五张表（`delivery_event` 等），并回补 W03.2 创建/成员/里程碑事件写点；先用表驱动单测锁定状态迁移、首次提交冻结验收标准及非法操作。

## 16. W04.1 版本/版本附件/决定/事件/回执结构、状态规则与事件回补（2026-12-28）

### 16.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 迁移 `1.10.4.1` | 新增 `migration/1.10.4/ddl/V1.10.4_1__delivery_revision.sql`：`delivery_revision`（`uk_org_milestone_revision`）、`delivery_revision_file`（`uk_attachment_id`、`uk_source_temp_id`、`idx_org_revision`）、`delivery_decision`（`uk_org_revision`）、`delivery_event`（`idx_org_project_time`）、`delivery_receipt`（`uk_org_actor_command_request`）；沿用 `VARCHAR(32)` 主键、组织/审计列、utf8mb4、不建物理外键 |
| 领域与常量 | `domain` 新增 5 个实体；常量新增 `DeliveryEventAction`、`DeliveryDecisionResult`、`DeliveryReceiptCommand`、`DeliveryMilestoneCommand`；`DeliveryConstants` 增加提交说明 ≤1000、决定原因 ≤500、请求号 8–64 位；i18n 增加 4 个冲突/自验文案 |
| 工作流规则 | `DeliveryWorkflowRules`：里程碑状态迁移矩阵（OPEN/CHANGES_REQUESTED→IN_REVIEW、IN_REVIEW→CHANGES_REQUESTED/ACCEPTED；ARCHIVED 优先 409 `project_closed`、ACCEPTED 再操作 409 `milestone_closed`、其余非法迁移 409 `revision_changed`）、`expectedVersion` 过期 409 `version_stale`、首次提交冻结验收标准（首次取里程碑标准去空白，后续忽略改动沿用冻结快照）、仅首次提交前可编辑里程碑、归档需 ≥1 里程碑且全部 ACCEPTED、禁止自验 403 `delivery.self_review.forbidden` |
| 事件回补 | 新增 `DeliveryEventService`（`@Transactional` REQUIRED）；`DeliveryProjectService#addProject` 写 `PROJECT_CREATED`（after=ACTIVE）；`saveMembers` 在同一事务对比旧/新成员清单，逐条写 `MEMBER_ADDED`、`MEMBER_REMOVED`、`MEMBER_ROLE_CHANGED`（detail JSON：`userId/role` 或 `userId/fromRole/toRole`）；`DeliveryMilestoneService#addMilestone` 写 `MILESTONE_CREATED`（after=OPEN） |
| 测试 | 新增 `DeliveryWorkflowRulesTest`（表驱动 55 例）与 `DeliveryEventServiceTest`（5 例）；更新 `DeliveryProjectServiceTest`/`DeliveryMilestoneServiceTest` 校验事件调用；更新 `DeliveryProjectControllerTests` 全新库断言（Flyway `1.10.4.1`、八表、7 个命名索引）并新增事件集成用例 |

### 16.2 验证记录

- 定向单测：`-Dtest=DeliveryWorkflowRulesTest,DeliveryEventServiceTest,DeliveryProjectServiceTest,DeliveryMilestoneServiceTest` → `Tests run: 83, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2425, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（W03.4 为 2365，新增 60 例）。
- 集成测试（Docker Desktop 29.8.2，`mysql:8.0.46` + `redis:8.10.3-alpine`）：`Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（124.8s）；新用例 `writesProjectMemberAndMilestoneEventsInBusinessTransaction` 校验创建/成员新增/角色变更/移除/里程碑事件字段与 JSON detail，且 409 过期版本与 400 非法标题不产生事件。
- 已有隔离库 `cordys-studio` 升级：停旧 W03.3 后端 PID 20360 → `mvn -pl app -am install -DskipTests -DskipAntRunForJenkins` 重建 `app-main.jar` → 原配置重启 8081；日志 `Successfully applied 1 migration to schema cordys-studio, now at version v1.10.4.1 (execution time 00:00.167s)`；表数 172 → 177；`delivery_*` 八表与索引存在、`delivery_event` 0 行；W01.3 客户 `536482835935010816` 与附件 `536482827345076225` 仍在；`/health` 返回 401（应用正常响应）。
- 未改动前端、未改动已发布迁移脚本；原版 `cordys-crm` 库未启动、未改动；隔离后端 8081 运行 W04.1 jar。

### 16.3 下一步

- W04.2：实现提交命令 `POST /delivery/revision/submit`（请求号与载荷校验、回执查询与同请求重放、项目行锁 → 权限 → 回执 → 状态/`expectedVersion` → 条件更新、插入 `delivery_revision`、`REVISION_SUBMITTED` 事件与 `delivery_receipt`）；先写服务层事务回滚测试；附件接入前只用测试夹具，不开放无附件提交入口。

## 17. W04.2 提交命令、版本序号、条件更新与同请求重放（2026-12-29）

### 17.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 提交命令服务 | 新增 `DeliveryRevisionService#submitRevision`：参数/请求号校验，编程式 `TransactionTemplate`（`READ_COMMITTED` + `REQUIRES_NEW`）内按项目行锁 → `requireDelivererAccess` 权限 → 查回执 → 里程碑行锁 → 状态/`expectedVersion` → 可用验收人 → 条件更新 → 插入 `delivery_revision` → `DeliveryRevisionFileBinder` 绑定附件 → `REVISION_SUBMITTED` 事件 → `delivery_receipt` 回执写入；任一失败整体回滚 |
| 载荷哈希 | 新增 `DeliveryPayloadHasher`：按固定字段顺序 `command/projectId/milestoneId/revisionId/expectedVersion/result/summary/tempFileIds` 以 `\n` 拼接后取 SHA-256（`summary` 去首尾空白并把 `\r\n` 归一为 `\n`，临时文件ID去重排序逗号连接）；新增 `DeliveryPayloadHasherTest` 12 例锁定规范向量 |
| 回执/重放/冲突 | 新增 `ExtDeliveryReceiptMapper.selectByRequest`；同键同载荷回放不可变事实（`replayed=true`，仅 `revisionId/milestoneId/revisionNo/submittedAt`），同键异载荷 409/101409（新增 `CrmHttpResultCode.REQUEST_CONFLICT(101409)`）；权限先于回执、回执先于状态；回执唯一键冲突回滚后新事务重查回执 |
| 条件更新与版本序号 | 新增 `ExtDeliveryMilestoneMapper.submitRevision`，按 `status IN ('OPEN','CHANGES_REQUESTED') AND lock_version=? AND revision_no=?` 条件更新（`status='IN_REVIEW'`、`current_revision_id`、`revision_no+1`、`lock_version+1`），影响行数非 1 则 409 `delivery.conflict.revision_changed`；重交沿用上一版本冻结 `criteria_snapshot`；首次提交标准去空白冻结；提交前校验可用验收人（否则 409 `delivery.conflict.reviewer_unavailable`） |
| 附件绑定 fail-closed | 新增 `DeliveryRevisionFileBinder` 端口与 `BindCommand`；生产上下文不注册实现，`submitRevision` 进事务前抛 400 `delivery.file.unavailable`，不开放无附件提交入口；集成测试注册 `FixtureRevisionFileBinder` 直接写 `delivery_revision_file`（可切换为写入后抛错验证回滚）；W04.3 提供生产实现 |
| 文案/错误码 | 新增 `REQUEST_CONFLICT(101409)`、`delivery.request.reused`、`delivery.file.unavailable`、`delivery.conflict.reviewer_unavailable`、`delivery.not_found` 及提交说明/文件/请求号参数校验文案（中英文）；`DeliveryErrors.requestConflict()/notFound()` |
| 测试 | 新增 `DeliveryPayloadHasherTest`（12）、`DeliveryRevisionServiceTest`（23，含事务回滚/条件更新/回放/冲突/并发唯一键分支）、`DeliveryRevisionSubmitIntegrationTests`（7）；`DeliveryEventServiceTest` 增 1 例（共 6） |

### 17.2 验证记录

- 定向单测：`-Dtest=DeliveryPayloadHasherTest,DeliveryRevisionServiceTest,DeliveryEventServiceTest` → `Tests run: 41, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2461, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（W04.1 为 2425，新增 36 例，无回归）。
- 定向集成测试（Docker Desktop 29.8.2，`mysql:8.0.46` + `redis:8.10.3-alpine`）：`-Dtest=DeliveryRevisionSubmitIntegrationTests` → `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`（93.1s）。覆盖：首次提交版本/附件/事件/回执字段与锁版本落库、同键同载荷回放、同键异载荷 101409、回执存在后撤权 403、负责人/验收人/非成员角色拒绝、夹具退回后重交 V2 沿用冻结标准且 V1 文件保留、文件绑定写入后失败整体回滚且同请求重试成功、缺可用验收人/过期 `expectedVersion` 无写入、同键并发提交只产生一条版本/事件/回执且一次 fresh+一次 replay。
- 集成测试说明：W04.2 不开放 HTTP 提交入口，测试直接调用服务层；测试线程通过 Shiro `Subject` + `SessionUser` 与 `OrganizationContext` 绑定与真实请求一致的权限上下文并在 `finally` 清理（并发线程各自绑定）。生产上下文未注册 binder，不会出现无附件提交入口。
- 未新增迁移脚本、未改动已发布迁移脚本；未改动前端；隔离库 `cordys-studio` 与 8081 后端保持 W04.1 状态（`1.10.4.1`，W04.2 无迁移）；原版 `cordys-crm` 库未启动、未改动。

### 17.3 下一步

- W04.3：临时文件上传/转正与正式绑定，提供 `DeliveryRevisionFileBinder` 生产实现（复用 `AttachmentService.appendTemp` 等既有附件机制，`sys_attachment.resource_id=revisionId`），补齐独立附件绑定与权限分支。
- W04.4：开放 HTTP `POST /delivery/revision/submit` 与 Web 首次提交；W05.1 实现退回/通过命令与验收回执（沿用 `DeliveryPayloadHasher` 的 `ADD_DECISION` 字段与 `REQUEST_CONFLICT`）。

## 18. W04.3 临时文件校验、正式附件绑定与独立附件权限分支（2026-12-31）

### 18.1 落地内容

| 范围 | 落地方式 |
| --- | --- |
| 临时文件校验 | 新增 `DeliveryRevisionFileValidator`：锁前校验空清单、非临时/已转正附件 ID、Redis 归属与 1 天有效期、临时目录存在性、仅 PDF/PNG（扩展名小写归一 + 文件头魔数复核）、单文件 ≤20MB、单版本合计 ≤40MB，生成文件名/大小/SHA-256 的 `ValidatedFile`；`requireUnused` 在事务内回执未命中后复查 `sys_attachment` 与 `delivery_revision_file.source_temp_id`，拒绝已使用临时文件 |
| 提交服务接入 | `DeliveryRevisionService#submitRevision` 锁前校验并暂存失败，事务内仍按项目锁 → 权限 → 回执判定，同键同载荷回放优先于临时文件失效/已使用，同键异载荷仍 409/101409；新请求才抛出校验/已使用错误且不锁里程碑不写记录；`BindCommand` 携带 `ValidatedFile` 列表（保留 8 参兼容构造） |
| 正式附件绑定 | 新增 `DeliveryRevisionFileBinderImpl`：校验元数据数量与顺序 → `AttachmentService.appendTemp` 生成 `sys_attachment` 独立正式附件（`resource_id=revisionId`、原文件名、大小、LOCAL、审计列）→ 逐条写 `delivery_revision_file`；不使用 `processTemp`、不暴露删除/清理路径；唯一键冲突转 400 `delivery.file.already_used` 回滚整个提交事务 |
| 独立附件权限分支 | 新增 `DeliveryAttachmentPermissionService`：`isRevisionResource` 识别版本资源；读取要求附件/版本/里程碑/项目同组织、负责人或项目成员、客户可读，否则 403 不可见；`rejectRevisionWrite()` 拒绝一切写入。`AttachmentPermissionService` 对交付版本附件分流（读只走版本分支，写恒拒绝）；`AttachmentService.delete`/`deleteForResourceCleanup`/`processTemp`/`batchCopyOfIdMap` 对版本附件一律 403 `delivery.file.immutable`；新增 `getTemporaryOwner` 供校验器读取归属 |
| 常量/哈希/文案 | `DeliveryConstants` 新增 20MB/40MB 上限；`DeliveryPayloadHasher.sha256Hex(byte[])`；中英文新增 `delivery.file.expired/forbidden/invalid/too_large`、`delivery.files.total_too_large`、`delivery.file.already_used`、`delivery.file.immutable` |
| 测试 | 新增 `DeliveryRevisionFileValidatorTest`(15)、`DeliveryRevisionFileBinderImplTest`(6)、`DeliveryAttachmentPermissionServiceTest`(10)、`IdGeneratorTestInitializer`；更新 `DeliveryRevisionServiceTest`(+5)、`AttachmentPermissionServiceTest`(+3)、`AttachmentServiceTest`(+5)、`DeliveryPayloadHasherTest`(+1)；改写 `DeliveryRevisionSubmitIntegrationTests` 为真实上传 + 生产绑定（7→11 例，`FixtureRevisionFileBinder` 改为 `@Primary` 委托包装） |

### 18.2 验证记录

- 定向单测：`-Dtest=DeliveryRevisionFileValidatorTest,DeliveryRevisionFileBinderImplTest,DeliveryAttachmentPermissionServiceTest,AttachmentPermissionServiceTest,AttachmentServiceTest,DeliveryRevisionServiceTest,DeliveryPayloadHasherTest` → `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS。
- 全量非集成单测：`Tests run: 2506, Failures: 0, Errors: 0, Skipped: 0`，BUILD SUCCESS（W04.2 为 2461，新增 45 例，无回归）。
- 定向集成测试（Docker Desktop 29.8.2，`mysql:8.0.46` + `redis:8.10.3-alpine`）：`-Dtest=DeliveryRevisionSubmitIntegrationTests` → `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`（106.2s）。覆盖真实临时上传与转正、附件权限预览/下载（负责人/成员/验收人通过；非成员/撤销成员/客户不可读/未知/跨组织 403）、版本附件写保护、非法/过期/他人/已用/已转正/超量拒绝且无部分成功、绑定失败整体回滚且重试成功、重交 V2 沿用冻结标准、缺验收人/过期版本无写入与同键并发只产生一条版本/事件/回执。
- 说明：预览接口经 Shiro `F_A_TOKEN` Cookie 过滤，测试以 `FileAccessTokenUtils.generateToken(sessionId)` 构造 Cookie；新增 `IdGeneratorTestInitializer` 避免静态 mock 把 `DEFAULT_UID_GENERATOR` 固化为 null 污染同 JVM 其他测试。未新增迁移脚本、未改动已发布迁移脚本、未改动前端；隔离库与 8081 后端保持 `1.10.4.1`；原版 `cordys-crm` 未启动未改动。

### 18.3 下一步

- W04.4：开放 HTTP `POST /delivery/revision/submit` 与 Web 首次提交（临时上传、附件清单、失败重试与同请求号重放）；W05.1 实现退回/通过 `ADD_DECISION` 与验收回执。
