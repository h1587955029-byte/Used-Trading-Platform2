# 购物车结算与订单闭环实现说明

## 已实现范围

- 购物车加入商品时累加数量，并校验商品状态、卖方身份和库存。
- 购物车数量调整同步写入数据库。
- `POST /checkout.do` 在同一事务内完成库存条件扣减、订单创建、商品价格快照、订单明细、购买记录和购物车清理。
- 结算令牌用于重复提交控制；同一令牌返回同一订单，不重复扣减库存。
- 新增“我的订单”和“订单详情”页面。
- 增加订单号、总金额、状态、幂等键，以及订单明细商品名、成交单价和小计字段。

## 关键类

- `OrderApplicationService`
- `OrderApplicationServiceImpl`
- `CheckoutController`
- `GoodsCarMapper.xml`
- `ShopInformationMapper.xml`
- `OrderFormMapper.xml`
- `GoodsOfOrderFormMapper.xml`
- `BoughtShopMapper.xml`

## 数据库升级

已有数据库执行：

```sql
source SQL/order_checkout_migration.sql
```

全新环境直接使用已更新的 `SQL/c2c.sql`。

## 构建与测试

项目以 JDK 8 为基线：

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk1.8.0_181'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
mvn clean test
```

当前结果：5 项单元测试通过。

## 已联调场景

- 正常结算：金额 140 元，库存 5 变为 3，购物车清理成功。
- 幂等重试：同一令牌返回同一订单，库存没有二次扣减。
- 失败回滚：库存不足时订单数不变，没有新增明细，购物车继续有效。

## 远程验证

- Pull Request: `#1`
- Workflow: `Java CI / build-and-test`
- Result: `success`
- Tests: `5` passed, `0` failed
- Artifact: `surefire-reports`

## 尚未完成的外部环节

容器化、云端部署和生产环境可观测性属于阶段 3 工作，不在本次订单闭环补丁范围内。
