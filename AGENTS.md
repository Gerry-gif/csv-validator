# CSV 数据校验台开发约定

## 工作范围与资料

- 按用户确认的阶段和范围工作。修改前先看 `git status -sb` 和相关文件，保留用户已有改动。按授权执行 Git 操作，不自行提交或推送。
- [需求基线](docs/requirements.md) 区分原始需求、补充约定和验收条件。[实施计划](docs/plan.md) 维护架构、接口和任务清单。涉及业务行为、数据一致性或架构的实质变更需先确认。
- [README](README.md) 记录可复现的运行方法、实测结果、耗时和限制。[AI 协作记录](AI_USAGE.md) 仅追加关键决策和已发生的验证，整体约一页。中文文档各自维护一份事实来源。

## 工程规范

- 后端使用 Java 21、Spring Boot、Maven Wrapper 和 Spring JDBC。优先用 record 表达不可变数据。按职责拆分类，避免单一实现的接口层和重复对象转换。
- 前端使用 Vue 3、TypeScript 和 Vite。通过相对路径 `/api` 调用真实后端。业务校验在后端执行，页面负责交互与展示。
- CSV 优先使用 Apache Commons CSV，区分业务序号和物理行号。解析、校验完成后再用 TransactionTemplate 一次保存任务及全部明细。
- 保留锁文件和 Wrapper。禁止将本地工具、真实名单、数据库、导出文件或凭据纳入版本控制。日志避免输出人员数据。

## 常用命令与验证

环境准备见 README。以下命令从仓库根目录运行。

| 用途 | 命令 |
| --- | --- |
| 后端测试与打包 | `(cd backend && ./mvnw test)`、`(cd backend && ./mvnw clean package)` |
| 后端开发服务 | `(cd backend && ./mvnw spring-boot:run)` |
| 前端依赖与开发服务 | `(cd frontend && npm ci && npm run dev)` |
| 前端交互测试 | `(cd frontend && npm test)` |
| 类型检查与构建 | `(cd frontend && npm run type-check)`、`(cd frontend && npm run build)` |

- 按改动范围执行验证。核心规则用明确预期的参数化测试，接口覆盖成功与失败。持久化测试使用独立临时 SQLite 文件，验证真实写入失败后的完整回滚。
- 业务交付前用浏览器走通上传、筛选、下载及重启后的历史查看。按实际结果勾选计划，报告未执行、失败或受限的检查，不能将构建成功当作业务验收通过。
