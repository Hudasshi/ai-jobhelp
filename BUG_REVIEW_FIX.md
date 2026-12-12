# AI 求职助手系统修复验收报告

- 修复日期：2026-11-09
- 工程目录：`C:\Users\胡大师\Desktop\基于 Spring Boot 与 Vue 的 AI 求职助手\AI求职助手系统`
- 原始复查报告：`C:\Users\胡大师\Desktop\基于 Spring Boot 与 Vue 的 AI 求职助手\BUG_REVIEW.md`
- 隔离数据库：`ai_jobs_review_fix_20261109`（MySQL 127.0.0.1:3306）
- 隔离 Redis：`127.0.0.1:6389`
- AI 模式：`AI_MOCK_MODE=always`，全程未连接真实付费模型
- 证据目录：`review-artifacts/fix-20261109`

## 1. 结论

原始报告中 12 个有证据支持的问题已全部处理。最终回归结果：

| 检查 | 结果 |
|---|---|
| Maven 全量测试 | 52 项通过，0 失败，0 错误，0 跳过 |
| 隔离 Redis 专项测试 | 3 项通过 |
| HTTP 全链路联调 | 219 项断言通过 |
| HTTP 认证/越权/事务专项 | 46/46 通过 |
| 前端生产构建 | 通过 |
| 浏览器全路由冒烟 | 全部页面通过 |
| 浏览器业务专项 | 14/14 通过，运行时未捕获异常 0 |

本次没有清空或重置现有数据库，没有删除用户数据，没有发起真实付费 AI 请求。

## 2. 12 个问题的修复映射

| 编号 | 修复内容 | 生产代码位置 | 验收证据 |
|---|---|---|---|
| P1-01 | Redis 计数不可确认时 fail-closed，不再使用进程内内存配额；退款不可确认时返回 `UNAVAILABLE`，交给补偿扫描 | `backend/src/main/java/com/qznu/jobhelper/support/quota/QuotaService.java:30`、`:253` | `maven-final.log`；Redis 故障测试 |
| P1-02 | 用户锁缩短为“抢占/成功落库/失败结算”；模型调用移到锁外；成功前重读任务和超时；晚到结果不覆盖 FAIL | `backend/src/main/java/com/qznu/jobhelper/task/TaskService.java:308`、`:389` | `TaskLifecycleReviewTest`；Maven 52 项通过 |
| P1-03 | 真实模型失败不再伪装成本地普通成功；SDK 重试关闭，改由业务显式重试并逐次记录；简化 Prompt 仅一次，全部失败任务 FAIL 并退款 | `backend/src/main/java/com/qznu/jobhelper/task/AiGateway.java:100`、`:124`、`:135` | `AiGatewayReviewTest`；Provider 503/超时测试 |
| P1-04 | 诊断总分按技能35%、项目30%、教育20%、表达15%固定权重复算，忽略模型自报 `score` | `TaskService.java:839`、`:1439` | 诊断权重测试通过 |
| P2-05 | 真实模型生成简历返回非法 JSON 或缺 `contentMd` 时任务失败，不再当普通成功 | `TaskService.java:757` | 非法/缺字段 JSON 参数化测试通过 |
| P2-06 | 每次真实外部尝试独立写一条 `ai_call_log`，重试成本可追溯 | `AiGateway.java:142`、`:160` | 重试逐次日志测试通过 |
| P2-07 | 上传解析失败时把简历版本从 `parsing` 收敛为 `failed` | `TaskService.java:466` | 空白/损坏 PDF/DOCX HTTP 用例通过 |
| P2-08 | 缺失 multipart 文件、超大文件映射为 HTTP 200 + code 400；10MB 限制提示明确 | `GlobalExceptionHandler.java:62`、`:83` | HTTP 专项上传拒绝 4/4 通过 |
| P2-09 | 能力库为空时禁止合成空白简历，返回 400 | `backend/src/main/java/com/qznu/jobhelper/resume/service/ResumeService.java:233` | HTTP 专项“无能力条目不能合成空白简历”通过 |
| P2-10 | 诊断失败时按 taskId 幂等写入 `status=failed` 的诊断记录和失败原因 | `TaskService.java:484` | 诊断失败测试通过 |
| P2-11 | 403 `ACCOUNT_INVALID` 时清理本地 token 并跳转登录，刷新仍停留登录页 | `frontend/src/api/http.js:57` | `ui-review.json` ACCOUNT_INVALID 用例通过 |
| P2-12 | 归档前提示未完成题数，归档后跳回投递看板 | `frontend/src/views/InterviewDetailView.vue:153` | `ui-review.json` 归档用例通过 |

## 3. 额外收敛的边界

### 3.1 扣费成功后的凭证读竞态

原实现会在 Lua 扣费成功后再读一次 Redis 凭证。若第二次读失败，用户可能已经扣费，
业务却误判为失败。现在 Lua 成功后直接使用本次请求已知的
`userId/date/generation/scene` 构造 `QuotaCharge`，不再依赖第二次网络读。

- 代码：`QuotaService.java:203`
- 测试：`QuotaServiceTest.voucherReadFailureAfterLuaSuccessMustNotReportChargeAsFailed`

### 3.2 前端表单校验和接口失败的未处理 Promise

登录、注册、改密在 Element Plus 校验失败时原本会留下未处理 Promise；能力保存和资料页
加载接口失败时也存在同类问题。现在校验失败只展示表单错误并提前返回，接口异常由统一
拦截器提示后安全结束，loading 仍会在 `finally` 中解除。

- 代码：
  - `frontend/src/views/LoginView.vue:96`
  - `frontend/src/views/RegisterView.vue:83`
  - `frontend/src/views/ProfileView.vue:102`
  - `frontend/src/views/ProfileView.vue:133`
  - `frontend/src/views/AbilityView.vue:208`
- 验收：最终 `ui-review.json` 的 `runtime.exceptions` 为空数组。

### 3.3 文档同步

`README.md` 已删除“Redis 不可用时使用内存计数”和“真实模型失败自动回退成本地普通成功”
的旧描述，改为实际行为：Redis fail-closed、真实模型重试/简化降级、全部失败任务 FAIL 并退款。

## 4. 最终执行记录

所有命令均从工程目录或对应子目录执行，结果为退出码 0：

| 命令 | 结果 | 日志 |
|---|---|---|
| `mvn.cmd test` | 52 tests, 0 failures, 0 errors, 0 skipped | `review-artifacts/fix-20261109/maven-final.log` |
| `mvn.cmd test -Dtest=QuotaRedisReviewIT` | 3 tests, 0 failures | `review-artifacts/fix-20261109/maven-redis-231441.log` |
| `node backend/scripts/http-integration.mjs` | 219 assertions passed | `review-artifacts/fix-20261109/http-revised-231433.log` |
| `node backend/scripts/http-review.mjs` | 46 PASS / 0 FAIL / 0 BLOCKED | `review-artifacts/fix-20261109/http-review-231454.log`、`http-review.json` |
| `npm.cmd run build` | Vite production build passed | `review-artifacts/fix-20261109/build-final-231328.log` |
| `npm.cmd run smoke:ui` | all routes passed | `review-artifacts/fix-20261109/ui-final-231504.log` |
| `node scripts/ui-review.mjs` | 14 PASS / 0 FAIL；runtime exceptions=0 | `review-artifacts/fix-20261109/ui-review-231542.log`、`ui-review.json` |

## 5. 测试覆盖与边界说明

- `QuotaFailureReviewTest`：Redis 脚本异常时必须拒绝 AI 操作。
- `QuotaRedisReviewIT`：真实隔离 Redis 下的并发上限、operationId 幂等、原代次退款和跨日退款。
- `AiGatewayReviewTest`：本地回环 Provider 模拟 503、超时、重试和逐次日志，不连接真实模型。
- `TaskLifecycleReviewTest`：锁、任务状态机、超时、晚到结果、模型异常和诊断权重。
- `TaskServiceResumeParseTest`：已适配新的“锁外准备 + 锁内落库”两阶段方法。
- HTTP 专项和浏览器专项均使用脚本创建的临时账号，结束后核验关联表清理。

未覆盖或不能视为已验证的部分：

1. 未调用真实付费模型，因此没有验证具体供应商的线上响应质量和计费；Provider 失败、
   超时和非法输出均通过本地可控 Mock 验证。
2. 前端构建只有 chunk 体积超过 500 kB 的警告，不影响构建成功；没有做性能基准。
3. 原始 `BUG_REVIEW.md` 保留为修复前证据，不改写其历史结论；本文件是修复后的验收结论。

## 6. 清理

本次启动的后端、前端和隔离 Redis 将在验收结束后停止；`8080`、`5173`、`6389`、`9333`
不保留监听。隔离数据库和证据目录保留用于复核，未操作生产库。
