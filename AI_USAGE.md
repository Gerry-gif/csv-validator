# AI 协作记录

用户确认业务边界与技术方案，提供独立审查结论并决定验收范围。Codex 负责实现、复现和验证。以下摘录来自项目对话，完整测试结果见 [README](README.md)。

## 1. 区分空白行、空字段和文件错误

> 用户：“注意区分空白行和空字段记录。”
>
> 用户：“保留解析校验完成后再开启写事务的方案。”

需求分析时，Codex 梳理了表头、空白行、列数、去重和导出等边界。用户确认首条非空记录作为表头，列数不一致时整份失败并提示位置。独立空白行跳过，`,, ` 仍占一个业务序号，依次报告姓名和邮箱必填错误。

考虑本地单用户和 1000 条的验收规模，用户批准 v1.1 方案。Codex 先写校验测试，再用 Commons CSV 读取逻辑记录。解析和校验完成后，`TransactionTemplate` 在同一事务中写入任务与明细，避免文件末尾出错时留下部分历史。

依据见[需求评审约定](docs/requirements.md)、[解析边界测试](backend/src/test/java/com/example/csvvalidator/CsvValidatorTest.java#L90-L158)和[写事务入口](backend/src/main/java/com/example/csvvalidator/ValidationService.java#L20-L29)。

## 2. 接口返回 503，SQLite 仍可能保存记录

> 用户转述独立审查发现：“接口返回 503，数据库却可能在连接清理过程中实际保存任务及明细。”
>
> 用户：“请独立核对原因并采用合适的修复方案。”

Codex 用独立临时 SQLite 库和两个连接复现。读锁允许写入却阻止 `COMMIT`。提交失败后事务仍然开放，此时释放读锁，连接恢复自动提交就可能把失败的上传写入数据库。

保留原事务边界，启用 `spring.transaction.rollback-on-commit-failure=true`，让事务管理器在连接清理前回滚。关闭配置做对照时再次出现多余任务，恢复配置后测试通过。另用真实 HTTP 请求持锁至返回 503，解锁后仍为原有 1 个任务、6 条明细。重试成功并停服后共 2 个任务、12 条明细，无延迟提交。

依据见[事务配置](backend/src/main/resources/application.yml#L8-L11)和[双连接回归测试](backend/src/test/java/com/example/csvvalidator/ValidationUploadTest.java#L209-L255)。

## 3. 从浏览器下载结果，重启后按同一任务复验

> 用户：“实际下载并检查两个 CSV 文件的内容。”
>
> Codex：“我特意在‘不合格’视图下载了两份文件，接下来会逐字段核对，再重启后端比对重新下载的内容。”

Codex 在真实浏览器上传[统一样例](samples/sample.csv)，合格为第 1、2、6 条，不合格为第 3、4、5 条。切换筛选时统计保持 6 / 3 / 3。刷新后停服，再用干净副本构建的 JAR 连接同一临时库，点击“重试”恢复历史，打开原任务，在“合格”视图重新下载两份文件。

两次下载的 `valid.csv` 均为 136 字节，`invalid.csv` 均为 194 字节，两组文件分别逐字节一致。数据库中原任务与六条明细逐列一致。

相关自动化验证见[前端交互测试](frontend/src/App.test.ts#L131-L205)和[历史及导出接口测试](backend/src/test/java/com/example/csvvalidator/HistoryExportTest.java#L53-L122)。
