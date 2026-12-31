OCI 是什么
Oracle Cloud Infrastructure（OCI）提供计算、存储和网络等云服务，用来运行应用。若问题发生在控制台登录、实例列表或资源限额，先选 OCI；如果应用报出 ORA 错误码，请同时保留错误码以便定位数据库连接问题。
来源：https://docs.oracle.com/en-us/iaas/Content/GSG/Concepts/baremetalintro.htm

OCI 控制台无法登录
先从激活邮件核对云账户名（租户名）、用户名和登录入口。找不到邮件时，在收件箱和垃圾邮件中搜索 Oracle 或租户名。若仍无法登录，请联系组织管理员，或从 Oracle 联系页面进入在线支持；不要把登录信息贴进聊天。
来源：https://docs.oracle.com/en-us/iaas/Content/GSG/Tasks/signinginIdentityDomain.htm

OCI 控制台找不到计算实例
先核对控制台顶部的区域，再检查实例所在区间（Compartment）。同一区间的实例可能分布在不同区域，切换区域后列表会变化。若仍不可见，请管理员核对查看权限；仅凭空列表不能判定资源被删除。
来源：https://docs.oracle.com/en-us/iaas/Content/GSG/Concepts/working-with-regions.htm

OCI 服务限额与配额
在治理与管理下打开 Limits, Quotas and Usage，核对区域，再按服务、范围和区间筛选。比较 Service Limit（限额）、Usage（已用）与 Available（剩余）。并非所有资源都能在此查到，记录缺失时请管理员核实。
来源：https://docs.oracle.com/en-us/iaas/Content/General/service-limits/view-tenancy.htm
