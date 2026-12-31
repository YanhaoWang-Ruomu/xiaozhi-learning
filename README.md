# 云栈支持台 · Oracle Ecosystem Support AI

**技术问题排查、支持工单与顾问预约，集中在同一个工作台。** 输入 `ORA-12514`，先查看监听器和服务注册的排查依据；仍未解决时，带着问题创建工单，或预约一次技术咨询。

面向澳大利亚高校 Work Integrated Learning（WIL）课程设计的独立实训项目。业务参照 Oracle 产品生态，使用公开文档与虚构客户。项目不隶属于 Oracle 或任何高校，不接入真实客户租户或官方服务请求系统。

![桌面工作台：技术咨询、四条产品线、推荐指南和最近会话](docs/images/workspace.png)

[课程任务与验收](docs/PRACTICUM.md) · [运行与配置](docs/RUNBOOK.md) · [前端与离线演示](frontend/README.md) · [本地检索逐题记录](evals/enterprise/20261231/local-search.json) · [意图分类实验](ml-intent/README.md)

## 三分钟演示

使用 Node.js 24，在仓库根目录执行：

```sh
npm --prefix frontend ci
npm --prefix frontend run build:demo
```

双击 `frontend/dist-demo/oracle-support.html`。不需要 Java、数据库或 API 密钥。也可以运行 `npm --prefix frontend run dev`，访问 [本地演示](http://127.0.0.1:5173/#demo)。

1. 按 **Ctrl / ⌘ + K** 搜索 `12514`，查看指南、收藏、阅读原厂资料，点击「带入对话」。
2. 发送问题，展开引用。点击「转为工单」，核对产品、类别和影响，保存草稿。提交前检查实际发送的内容。
3. 追加一次排查进展，关闭工单，再用进展中的词检索历史。关闭记录仍保留时间线。
4. 进入「顾问预约」，按墨尔本当地时间选场次，生成草稿并单独确认；试一次取消和刷新。预约记录随会话切换。

| 场景 | 实现与边界 |
| --- | --- |
| OCI | 登录入口、区间与区域、服务限额、成本分析、官方 SR 与本地工单的区别 |
| Oracle Database | 区分别名解析、服务未注册及监听器不可达，覆盖 ORA-12154、12514、12541 |
| MySQL | 区分 2002、2003 与 1045，避免把连接问题一律归咎于密码 |
| Fusion Cloud | 业务模块、计划流程输出、缺少 Output 或格式不可用 |
| 本地服务台 | 问题分类、人工确认、幂等写入、状态核对、技术顾问排班 |

## 两种运行方式

| | 单文件演示 | 服务端工作台 |
| --- | --- | --- |
| 回答 | 随包指南、中文双字与错误码检索、带权 BM25、引用原文 | Qwen + LangChain4j、SSE、Pinecone 混合检索、重排与证据检查 |
| 数据 | 单一演示用户，存在当前浏览器；可重置 | 登录、会话隔离与 CSRF；MongoDB 保存会话、工单和草稿；MySQL 事务管理名额 |
| 写入 | 仅模拟本机状态转换 | 课程系统真实持久化，不创建 Oracle 官方 SR |
| 额外工具 | 全局搜索、收藏、会话导出、深色模式、移动端菜单 | 另有 AI 工程实验室、只读 MCP、可选 OTLP 追踪 |

离线版不会调用云模型，联网仅用于用户主动打开外部参考链接。浏览器资料不适合保存真实客户数据。服务端聊天不能代替确认或通知生产值班团队。遇到真实生产中断应使用组织的正式升级渠道。

## 技术与验证

Vue 3.5、Vite 8、原生 ES 模块、Java 17、Spring Boot 3.5、MyBatis-Plus、MySQL 8.4、MongoDB。评测服务与分类实验分别使用独立 Python 进程。

- [前端](frontend/)：统一 API 客户端、流式解析、异常状态核对。浏览器测试覆盖离线 HTML、断网、丢失回包、手机预约和工单时间线。
- [服务端](backend/)：聊天前置检查、可验证的工具结果、按账户授权、条件更新及容量约束。
- [知识库](backend/src/main/resources/knowledge/)：9 份指南、31 个小节。带外链的产品说明可回溯到 Oracle 或 MySQL 原始文档。
- [检索回归](evals/retrieval-v2-enterprise.jsonl)：34 道有依据、6 道无支持依据的固定开发用例，检查 41 条引文。结果仅衡量这套题上的本地检索。
- [评测任务](python-eval/)：离线复算与异步任务恢复。合成意图实验在 30 条留出样本上，规则基线 24 条正确、逻辑回归 17 条正确，未将分类器接入业务写操作。
- [持续集成](.github/workflows/ci.yml)：真实临时数据库、受控 HTTP/SSE、前端依赖审计、独立示例、浏览器验收和 JAR 静态资源逐字节校验。

早期原型的文档保留在 [归档](docs/archive/medical/)。`evals/results`、`evals/baselines`、`evals/portfolio`、`evals/ml-intent` 和 `evals/legacy-medical` 是历史材料，不作为本版的测试成绩或线上效果证明。
