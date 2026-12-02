-- 购物车结算与订单闭环升级脚本
-- 适用原项目 MySQL 5.7/8.0。执行前请备份 c2c 数据库。

ALTER TABLE `orderform`
    ADD COLUMN `order_no` varchar(32) DEFAULT NULL,
    ADD COLUMN `total_amount` decimal(10,2) NOT NULL DEFAULT '0.00',
    ADD COLUMN `status` varchar(20) NOT NULL DEFAULT 'CREATED',
    ADD COLUMN `idempotency_key` varchar(64) DEFAULT NULL;

-- 为历史订单补充可识别的订单编号和状态。
UPDATE `orderform`
SET `order_no` = CONCAT('LEGACY-', `id`),
    `status` = 'LEGACY'
WHERE `order_no` IS NULL OR `order_no` = '';

ALTER TABLE `orderform`
    MODIFY COLUMN `order_no` varchar(32) NOT NULL,
    ADD UNIQUE KEY `uk_orderform_order_no` (`order_no`),
    ADD UNIQUE KEY `uk_orderform_idempotency` (`idempotency_key`);

ALTER TABLE `goodsoforderform`
    ADD COLUMN `name_snapshot` varchar(50) DEFAULT NULL,
    ADD COLUMN `price_snapshot` decimal(10,2) DEFAULT NULL,
    ADD COLUMN `subtotal` decimal(10,2) DEFAULT NULL;

ALTER TABLE `boughtshop`
    ADD COLUMN `ofid` int(11) DEFAULT NULL;

ALTER TABLE `goodscar`
    ADD KEY `idx_goodscar_uid_display` (`uid`, `display`),
    ADD KEY `idx_goodscar_sid_uid` (`sid`, `uid`);
