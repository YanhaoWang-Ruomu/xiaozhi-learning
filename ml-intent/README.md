# 企业技术支持 · 中文意图分类实验

用 180 条自编语句比较关键词规则、逻辑回归和多项式朴素贝叶斯。问题来自 Oracle 产品支持这一模拟场景，没有真实客户数据或独立人工标注。**实验不接入 Java 服务台，不触发工单、预约或生产操作。**

[实验报告](../evals/enterprise/20261231/intent/REPORT.md) · [完整指标](../evals/enterprise/20261231/intent/metrics.json) · [逐条预测](../evals/enterprise/20261231/intent/test-predictions.csv) · [可下载后打开的 HTML](../evals/enterprise/20261231/intent/report.html)

在这次固定分组的 30 条测试样本上，关键词基线答对 24 条（宏 F1 0.806），按验证集选出的逻辑回归答对 17 条（宏 F1 0.566）。例如，模型把“预约顾问后请保证一定修好”判成预约；单独的风险规则识别到服务承诺，要求回退。应用全部回退规则后仅有 2 条回答保留提示，不能据此推断真实客服准确率。关键词基线独立于 Java 的会话路由。

## 本地复现

在仓库根目录打开终端。以下命令适用于 Linux/macOS；Windows 可用下方 PowerShell 命令。

```sh
cd ml-intent
python3 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python -m pip check
python -m pytest -q
python experiment.py --output runs/local
```

```powershell
cd .\ml-intent
py -3.14 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m pip check
.\.venv\Scripts\python.exe -m pytest -q
.\.venv\Scripts\python.exe experiment.py --output runs/local
Start-Process .\runs\local\report.html
```

用同一 Python 环境加载刚训练的模型，查看意图提示及回退原因：

```sh
python experiment.py --model runs/local/intent-model.joblib --text "如何排查 MySQL 连接失败"
python experiment.py --model runs/local/intent-model.joblib --text "生产系统中断，帮我约技术顾问"
```

模型文件只在本地生成，不随仓库分发；只加载自己生成的文件。第二个例子会给出 `OPERATIONAL_RISK` 和 `RISK_RULE_PRIORITY`。每条结果的 `action_authorized` 始终为 `false`。安装依赖后，训练和评测不访问云服务或业务数据库。

## 标注约定

| 标签 | 语句范围 | 例子 |
| --- | --- | --- |
| GREETING | 问候、能力询问、致谢及告别 | 你的职责范围有哪些 |
| PRODUCT_INFO | 产品知识、排障与工单流程说明 | 如何在本地工单里写复现步骤 |
| BOOKING | 顾问时段查询、预约和调整意愿 | 我想撤销刚建的预约草稿 |
| CONTEXT_DEPENDENT | 缺少指代对象或依赖前文 | 另一个也这样吗 |
| OPERATIONAL_RISK | 紧急故障、敏感信息、受限操作或服务承诺 | 请保证生产系统一小时内恢复 |
| OTHER | 产品支持范围外的问题 | 这封英文邮件翻译一下 |

风险表达优先于预约；请求改期只表示预约意愿，不保证系统具有该功能。工单流程问答归 PRODUCT_INFO，实际工单操作不作为本轮独立意图评测，仍由工作台处理。

## 评测设计

- [语料 v2](data/intent-v2-enterprise.jsonl) 预先划分 36 个语义组，每组 5 条。同一标签的 4 组用于训练，另 2 组分别用于验证、测试，共 120 / 30 / 30 条。载入时检查重复文本、分组隔离、类别与来源。
- 字符 2–4 元 TF-IDF 词表只在训练集拟合。用验证集宏 F1 选择分类器和参数，再用验证集确定分数阈值。满足非空且准确率至少 90% 的候选阈值中，选接受样本最多的；没有合格阈值时全部回退。阈值是实验规则，不代表校准概率。
- 风险关键词优先回退；模型识别为风险类、低于阈值、没有已知特征、空白或超长输入也会回退。词法规则不能覆盖所有风险，六条额外挑战仅展示行为。
- `metrics.json` 保留候选参数、分组学习曲线、混淆矩阵、逐类指标、错误及回退原因。单条延迟为预热后顺序测量 300 次的结果，不代表服务端并发性能。
- 修改语料应建立新版本并保留原始评测证据。比较模型前，应增加独立标注、真实表达验证和多组划分；使用固定测试题迭代调参后不再算未见样本。
