# 运行手册

仅体验产品请先看[单文件版](../frontend/README.md)。以下步骤用于本地开发或实训服务器，在仓库根目录执行。课程系统不连接企业真实账号。

## 准备环境

- Java 17 JDK、Maven 3.9、Node.js 24、MySQL 8.4、MongoDB 7 或 8。使用独立的空数据库，禁止直接在旧版业务库运行 SQL。
- 由数据库管理员按文件名顺序运行 [sql/](../sql/) 下的 001–007，数据库固定为 `enterprise_support`。为独立的应用账号 `enterprise_app` 配置该库的 SELECT、INSERT、UPDATE、DELETE 权限。应用启动时校验初始化标记并补齐排班，默认不会导入旧数据。MySQL 默认要求 TLS。
- MongoDB 默认地址 `mongodb://127.0.0.1:27017/enterprise_support`；可通过 `SPRING_DATA_MONGODB_URI` 指定本次实训的独立实例。账号需可创建集合、索引和读写业务文档。
- 通过运行环境设置 `MYSQL_PASSWORD`、`DASHSCOPE_API_KEY`。其他变量：`MYSQL_USERNAME`、`SPRING_DATASOURCE_URL`、`PINECONE_API_KEY`、`PINECONE_INDEX_HOST`。不要将密钥写入版本库或命令行。Qwen 和向量检索需各自的有效服务权限，模型请求可能产生费用。

## 构建与启动

```sh
npm --prefix frontend ci
npm --prefix frontend run build
npm --prefix frontend run build:demo
mvn -B -ntp -f backend/pom.xml -Prelease-ui clean package
java -jar backend/target/enterprise-support-backend-1.0-SNAPSHOT.jar --server.address=127.0.0.1
```

打开 [本地工作台](http://127.0.0.1:8081)，注册测试账号并登录。开发时可另开终端运行 `npm --prefix frontend run dev`，端口 5173 的 /api 请求将代理到 8081。以 HTTPS 方式部署时设置 `APP_COOKIE_SECURE=true`。发布包中的 Windows 启动脚本使用包内配置并绑定回环地址。

## 同步云知识库（按需）

浏览器指南和单文件演示不依赖此步骤。服务端向量检索使用 text-embedding-v3 与独立的 1024 维 Pinecone 索引；填写索引 Host 及密钥。先检查 [知识清单](../backend/src/main/resources/knowledge/catalog.txt) 的内容是否适合发送至供应商。仅由管理者停服后运行一次：

```sh
java -jar backend/target/enterprise-support-backend-1.0-SNAPSHOT.jar --spring.main.web-application-type=none --enterprise.knowledge.sync-once=true
```

命令在初始化依赖后同步，完成后退出。相同版本复用已有向量。`INDEXING` 表示索引尚未最终可读，等待后用已登录的 `GET /api/knowledge/pinecone/status` 核对。普通注册用户没有 HTTP 同步权限。修改指南后要重新构建前端、演示文件与 JAR，并同步新版本。没有有效云凭据时请使用离线版。

## 验证与恢复

```sh
npm --prefix frontend run eval:search
npm --prefix frontend run test:ci
npx --prefix frontend playwright install chromium
npm --prefix frontend run test:browser
npm --prefix mcp ci --ignore-scripts
npm --prefix mcp test
python scripts/check-release.py --jar backend/target/enterprise-support-backend-1.0-SNAPSHOT.jar --dist frontend/dist --demo frontend/dist-demo/oracle-support.html
```

后端数据库测试需单独的临时 MySQL 端口 13307、MongoDB 端口 27017，以及 `ENTERPRISE_TEST_MYSQL_USER`、`ENTERPRISE_TEST_MYSQL_PASSWORD`。仅对隔离的测试实例授予创建和删除测试库的权限。具体配置参见 [CI](../.github/workflows/ci.yml)。

```sh
mvn -B -ntp -f backend/pom.xml -Denterprise.auth.integration=true -Denterprise.mysql.integration=true -Prelease-ui clean verify
```

- 浏览器未收到工单写入回包时，先核对当前账号记录，重试保持同一个请求编号。预约操作未核实时，先同步相应会话的草稿和状态，再解除锁定。聊天中断不自动重发消息。
- 上线前备份两个数据存储，记录配置、知识库版本及应用提交。若升级失败，停服并回到前一版应用与其对应的数据库快照，先验证账号隔离、工单时间线和咨询名额，再开放访问。历史数据不直接导入本版。
- MCP 使用 `ENTERPRISE_MCP_URL` 指向本机、`ENTERPRISE_MCP_USERNAME` 和 `ENTERPRISE_MCP_PASSWORD` 登录演示账号；运行 `node mcp/server.mjs`，只开放查知识和查场次两个工具。
- Python 模块参见 [离线评测任务](../python-eval/README.md) 与 [意图分类实验](../ml-intent/README.md)。
