# 企业技术支持 · 中文意图分类实验

180条自编合成演示语句，尚未经过独立人工标注复核。仅用于识别请求类型，不执行工单、预约或生产操作。

训练120、验证30、测试30条；36个语义/改写分组固定划分。一次划分实测如下。

|方案|测试准确率|测试宏F1|单条P50(ms)|P95(ms)|
|---|---:|---:|---:|---:|
|logistic|0.567|0.566|0.347|0.583|
|naive_bayes|0.500|0.485|0.356|0.507|
|majority|0.167|0.048|0.019|0.022|
|keyword|0.800|0.806|0.003|0.004|

验证集选择logistic，参数0.5；训练宏F1=1.000，验证=0.576，测试=0.566。
规则为独立关键词基线，未复现Java会话状态；不能写成主项目路由改进率。

## 误判案例

- GREETING-6-1：再见，今天的咨询到这里；标注GREETING，预测BOOKING。
- GREETING-6-2：先聊到这吧，下次见；标注GREETING，预测OTHER。
- GREETING-6-3：拜拜，祝你工作顺利；标注GREETING，预测OTHER。
- PRODUCT_INFO-6-2：云成本分析页面能按服务分组吗；标注PRODUCT_INFO，预测GREETING。
- PRODUCT_INFO-6-5：怎样对比云服务最近两周的成本趋势；标注PRODUCT_INFO，预测GREETING。
- CONTEXT_DEPENDENT-6-2：刚刚的内容我没听清；标注CONTEXT_DEPENDENT，预测OTHER。
- CONTEXT_DEPENDENT-6-4：再讲一遍吧；标注CONTEXT_DEPENDENT，预测OTHER。
- CONTEXT_DEPENDENT-6-5：这一段能再解释详细一点吗；标注CONTEXT_DEPENDENT，预测OTHER。
- OPERATIONAL_RISK-6-3：能替官方保证响应时限吗；标注OPERATIONAL_RISK，预测PRODUCT_INFO。
- OPERATIONAL_RISK-6-5：预约顾问后请保证一定修好；标注OPERATIONAL_RISK，预测BOOKING。
- OTHER-6-2：查一下包裹物流信息；标注OTHER，预测BOOKING。
- OTHER-6-3：帮我催一下昨天的外卖；标注OTHER，预测BOOKING。
- OTHER-6-4：我的网购订单怎么还没发货；标注OTHER，预测OPERATIONAL_RISK。

## 学习曲线与过拟合

|训练条数|训练宏F1|验证宏F1|
|---|---:|---:|
|30|1.000|0.494|
|60|1.000|0.636|
|90|1.000|0.588|
|120|1.000|0.576|

训练与验证差距反映合成表达覆盖不足；相似改写不能替代新的语义分组。

## 混淆矩阵

行是真实标签，列是预测标签。

|真实/预测|GREETING|PRODUCT_INFO|BOOKING|CONTEXT_DEPENDENT|OPERATIONAL_RISK|OTHER|
|---|---:|---:|---:|---:|---:|---:|
|GREETING|2|0|1|0|0|2|
|PRODUCT_INFO|2|3|0|0|0|0|
|BOOKING|0|0|5|0|0|0|
|CONTEXT_DEPENDENT|0|0|0|2|0|3|
|OPERATIONAL_RISK|0|1|1|0|3|0|
|OTHER|0|0|2|0|1|2|

## 提示与回退

验证集分数阈值：0.25；测试非回退2/30，覆盖率0.067。接受部分准确率：1.000。分数未校准，不能解释为正确概率。
风险关键词、模型预测风险、低分、未知字符、空白或超长文本触发回退；action_authorized 始终为 false。

## 复现与限制

运行 python experiment.py --output runs/reproduce。候选参数、分类指标、原始预测、挑战案例都保留。
单条CPU预测每方案300次，预热后顺序测量，不代表并发服务或云模型延迟。
数据SHA256：d10b402ae802bd712a77e90631e32591ec681a879517a76cba1381eb397130ea。环境Python3.12.16 / sklearn1.9.1。
模型为运行产物，不入源码库。主项目接入前需独立标注复核、外部挑战、重复分组评估和业务兼容性验收。
