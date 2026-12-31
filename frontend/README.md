# 云栈支持台 · Vue 工作台

在本目录用 Node.js 24 执行 `npm ci`，再按用途选择命令。

| 命令 | 用途 |
| --- | --- |
| `npm run dev` | 登录页连接本机 8081，点击「免登录，体验本地演示」进入独立工作区 |
| `npm run build:demo` | 输出可直接双击的 `dist-demo/oracle-support.html`，内嵌 Vue、图标、样式和知识库 |
| `npm run build` | 生成用于 Spring Boot 的 `dist/`，需与后端一同部署 |
| `npm run eval:search` | 用固定题集校验本地检索和引文 |
| `npm run test:ci` | 组件、SSE、登录、工单、预约及异常恢复 |
| `npm run test:browser` | 先构建演示，再运行离线及受控 HTTP 交互；提前运行 `npx playwright install chromium` |

**快捷操作：** Ctrl / ⌘ + K 搜索；Enter 发送，Shift + Enter 换行；输入法候选阶段不会触发发送。最近会话搜索只筛选已加载的标题。收藏和主题偏好属于当前浏览器。

**离线版：** 使用支持 ES 模块、Web Storage 的现代浏览器打开。资料只保存在当前浏览器，移动文件或换浏览器可能无法访问原记录。侧栏底部的重置会清除演示会话、工单、预约和收藏。联网模式的账号服务和云模型不会被本地演示调用。

**开发：** 指南由 Vite 读取后端知识清单，不复制维护第二份文本。修改资料后重启开发服务器或重新构建。接口适配位于 [src/api](src/api/)，本地检索位于 [search.js](src/search.js)。
