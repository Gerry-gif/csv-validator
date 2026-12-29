# CSV 数据校验台

本地单用户人员名单校验工具。当前完成工程初始化，首页显示后端与 SQLite 的实际连接状态。上传、校验、历史记录和下载尚未实现。范围与进度见[需求基线](docs/requirements.md)和[实施计划](docs/plan.md)。

## 本地运行

验证环境为 macOS Apple Silicon、JDK 21、Node.js 24 和 npm 11。Maven Wrapper 固定 Maven 3.9.16，无需全局安装 Maven。首次构建需要访问 Maven Central 和 npm 仓库。JDBC 驱动自带 SQLite，无需启动数据库服务。

本次初始化已在本机仓库的 `.tools/` 放置 JDK 和 Node，未纳入 Git。在**两个终端**分别进入仓库根目录后执行以下命令。其他机器请自行准备 JDK 21 和 Node 24，并跳过这两行。

```sh
export JAVA_HOME="$PWD/.tools/amazon-corretto-21.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PWD/.tools/node/bin:$PATH"
```

**终端一** 启动后端。

```sh
cd backend
./mvnw clean package
java -jar target/csv-validator-0.0.1-SNAPSHOT.jar
```

默认监听 `127.0.0.1:8080`。数据目录默认为 `~/.csv-validator`，可在启动前设置环境变量 `CSV_VALIDATOR_DATA_DIR` 指定其他可写目录。首次建立连接时创建或打开 `history.db`。阶段一不创建业务表。

**终端二** 启动前端。

```sh
cd frontend
npm ci
npm run dev
```

打开 [本地页面](http://127.0.0.1:5173/)。首页通过 Vite 的 `/api` 代理请求后端。两个终端分别按 Ctrl+C 停止服务。代理用于 Vite 开发服务，静态构建产物自身不包含代理。

## 验证

两个服务运行时，在另一终端检查直连和代理。两次应返回一致的 `UP` 状态与 SQLite 版本号。

```sh
curl -fsS http://127.0.0.1:8080/api/health
curl -fsS http://127.0.0.1:5173/api/health
```

前端在 `frontend/` 执行 `npm run type-check` 和 `npm run build`。后端在 `backend/` 执行 `./mvnw clean package`。当前阶段未编写或执行后续业务验收测试。

## 阶段一实测

2026-12-29 本机时间 11:07:03 至 11:12:53，从环境检查至复验共 5 分 50 秒，含工具下载和首次依赖解析。

| 检查 | 实际结果 |
| --- | --- |
| 后端 | JDK 21.0.13.1，Spring Boot 4.2.1。Maven 打包和离线重建通过，可执行 JAR 在 8080 启动。当前无后端测试用例。 |
| 前端 | Node 24.24.0、npm 11.21.3。锁文件离线重装、类型检查、构建和 5173 启动通过。npm 提示可选依赖 fsevents 的安装脚本未明确授权，本次未放宽脚本权限，启动和构建正常。 |
| 连通性 | 直连和代理均返回 HTTP 200、UP 和 SQLite 3.55.0。浏览器显示“后端已连接 · SQLite 3.55.0”。数据库只读快速检查为 ok，业务表 0 张。验证后已停止两个服务。 |
| [验收样例](samples/sample.csv) | UTF-8 文件逐字节核对通过，220 字节，含表头 7 行，每行 3 列。 |

## 数据与安全

请勿将真实名单、导出结果和本地数据库提交到仓库。按已确认的导出约定，后续 CSV 下载将保留清理后的字段值。电子表格软件可能把以 `=`、`+`、`-`、`@` 等字符开头的值解释为公式。对来源不明的文件，建议先用纯文本编辑器查看，或在导入时将各列设为文本，避免直接双击打开。
