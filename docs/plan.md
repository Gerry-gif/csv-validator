# 技术方案与实施进度 v1.1

[需求与验收标准](requirements.md) 定义业务行为。下列时间为预算，实际耗时和运行结果见 [README](../README.md)。

## 架构与数据

- 同仓库独立工程。前端使用 Vue 3、TypeScript 和 Vite，开发时代理 `/api`。后端使用 Java 21、Spring Boot MVC、Maven Wrapper 和 Spring JDBC。
- 单次上传同步处理。Apache Commons CSV 读取逻辑记录，后端检查文件结构、清理字段、执行基础校验和任务内邮箱去重，最后汇总。业务序号独立于物理行号，异常定位优先使用解析器提供的位置。
- 以 Java record 表达不可变数据，单一实现的服务使用具体类。上传和历史详情共用响应结构，前端本地筛选，下载按保存的完整任务生成。
- SQLite 默认文件为 `~/.csv-validator/history.db`。启用外键，连接池上限为 1。启动时以幂等脚本建表。

| 表 | 字段及约束 |
| --- | --- |
| `validation_task` | `id` 主键、`file_name`、`uploaded_at`（UTC 毫秒）、`total_count`、`valid_count`、`invalid_count`。计数非负且总数等于两类之和。 |
| `validation_record` | `task_id` 外键、`record_no`（从 1 开始）组成联合主键。保存清理后的 `name`、`email`、`department` 和 `errors`（JSON 数组文本）。空字段存空字符串，错误数组为空即合格。 |

解析校验全部完成后，用 `TransactionTemplate` 在同一事务内插入任务并批量写入明细。任一步失败整体回滚，提交后返回成功。详情和下载读取已保存的明细，不重新校验。

## 接口约定

`GET /api/health` 用于检查 SQLite 连接和 Vite 代理。下表列出四个业务接口。

| 方法和路径 | 成功响应 |
| --- | --- |
| `POST /api/validations` | 以 `multipart/form-data` 的 `file` 字段上传单个文件，返回 201 和任务详情。 |
| `GET /api/validations` | 200，任务摘要数组，按上传时间、ID 双倒序。 |
| `GET /api/validations/{id}` | 200，任务详情，明细按原记录序号升序。 |
| `GET /api/validations/{id}/exports/{filename}` | 200，CSV 附件。文件名仅允许 `valid.csv` 或 `invalid.csv`，使用 UTF-8 BOM 和 CRLF。 |

- 摘要包含 `id`、`fileName`、`uploadedAt`（ISO 8601）、`totalCount`、`validCount`、`invalidCount`。详情增加 `records` 数组，每项包含 `recordNo`、`name`、`email`、`department`、`valid` 和 `errors`（字符串数组）。
- 业务错误返回 `code`、`message`，可附 `lineNumber`。参数错误 400，任务不存在 404，上传超限 413，文件解析失败 422，存储错误 500，数据库繁忙 503。上传仅响应 JSON，不兼容的 Accept 返回 406。记录不合格属于正常结果。上传响应丢失时提示先检查历史，避免自动重试。
- 工作台成功上传后将任务 ID 写入 URL 片段 `#/result/{id}`。历史列表使用 `#/history`，历史详情使用 `#/history/{id}`。刷新时按 ID 查询，筛选不改变统计和下载内容。

## 实施清单（共 180 分钟）

### 阶段一 · 工程初始化（15 分钟）

- [x] 检查环境，初始化前后端、Maven Wrapper、SQLite、Vite 代理和 Git 忽略规则。
- [x] 建立五份中文项目文档，逐项核对原始样例 `samples/sample.csv`。
- [x] 验证后端启动及构建、前端启动及类型检查和构建。
- [x] 直连后端并经 Vite 访问探针，确认 SQLite 实际连接和代理可用。

### 阶段二 · 上传到展示（50 分钟）

- [x] 实现 CSV 解析、校验、统计和上传接口，创建两表并事务保存。
- [x] 完成工作台上传及结果展示，自动化测试和页面联调均得到样例 6 条、合格 3 条、不合格 3 条，核对一条任务与六条明细。
- [x] 通过独立 SQLite 写入失败测试及真实服务重启复查，核对失败回滚和幂等建表。

### 阶段三 · 规则与可靠性（35 分钟）

- [x] 完善异常响应与位置提示，用 JUnit 参数化测试覆盖 CSV 边界、邮箱转义反例、Unicode 去重和 1000 条验收文件。
- [x] 逐条核对 1000 条混合、1000/1001 条全合格、全不合格及仅表头的响应和数据库，验证解析失败、提交失败及第 501 条写入失败不留部分数据。

### 阶段四 · 历史与下载（35 分钟）

- [x] 实现历史列表、详情、筛选和两种导出，复用结果展示组件。
- [x] 用 MockMvc 覆盖四个业务接口，核对排序、空结果、导出内容和特殊字符。

### 阶段五 · 验收与交付（45 分钟）

- [x] 完成后端及前端组件测试、类型检查和构建，在独立空缓存与干净的项目副本中验证运行说明。
- [x] 在真实浏览器上传、筛选、下载，验证刷新与停服重试，重启后复查同一历史任务并逐字节核对两份下载。
- [x] 对照需求验收，补充仅表头及缺列样例，记录实际耗时、测试结果、已知限制、CSV 公式风险和 AI 协作过程，检查 Git 状态。
