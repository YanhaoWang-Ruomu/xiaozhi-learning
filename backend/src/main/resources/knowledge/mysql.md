MySQL 8.4 报错 2003，连接被拒绝
先检查 MySQL 服务是否运行，再核对客户端目标主机和 TCP 端口是否与服务端监听配置一致。若仅某个环境受影响，记录客户端版本、网络环境和失败时间，交给授权管理员进一步定位。
来源：https://dev.mysql.com/doc/refman/8.4/en/problems-connecting.html

MySQL 8.4 报错 2002，找不到本地套接字
在 Unix 系统上，localhost 通常通过本地 Unix 套接字连接。请核对服务是否运行，以及客户端与服务端的套接字文件路径是否一致。使用 127.0.0.1 则通常通过 TCP 连接，排查时应区分两种方式。
来源：https://dev.mysql.com/doc/refman/8.4/en/problems-connecting.html

MySQL 8.4 报错 1045，Access denied
核对应用使用的用户名、连接来源主机及客户端加载的配置，确认没有沿用过期设置。报错中的 using password: YES 仅表示尝试时提供了口令，不能证明口令正确。请管理员核对账户匹配关系，不要在工单中发送凭据。
来源：https://dev.mysql.com/doc/refman/8.4/en/problems-connecting.html
