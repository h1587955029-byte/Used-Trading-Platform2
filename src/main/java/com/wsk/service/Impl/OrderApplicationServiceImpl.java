package com.wsk.service.Impl;

import com.wsk.bean.CheckoutResult;
import com.wsk.dao.BoughtShopMapper;
import com.wsk.dao.GoodsCarMapper;
import com.wsk.dao.GoodsOfOrderFormMapper;
import com.wsk.dao.OrderFormMapper;
import com.wsk.dao.ShopInformationMapper;
import com.wsk.error.BaseException;
import com.wsk.pojo.BoughtShop;
import com.wsk.pojo.GoodsCar;
import com.wsk.pojo.GoodsOfOrderForm;
import com.wsk.pojo.OrderForm;
import com.wsk.pojo.ShopInformation;
import com.wsk.service.OrderApplicationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/**
 * 购物车结算与订单创建的事务服务。
 *
 * <p>该类把库存、订单主表、订单明细、购买记录和购物车更新放入同一事务，
 * 避免原项目各 Service 独立写入造成的数据不一致。</p>
 */
@Service
public class OrderApplicationServiceImpl implements OrderApplicationService {
    private static final String ORDER_STATUS_CREATED = "CREATED";
    private static final String ORDER_STATUS_PROCESSING = "PROCESSING";

    private final GoodsCarMapper goodsCarMapper;
    private final ShopInformationMapper shopInformationMapper;
    private final OrderFormMapper orderFormMapper;
    private final GoodsOfOrderFormMapper goodsOfOrderFormMapper;
    private final BoughtShopMapper boughtShopMapper;

    public OrderApplicationServiceImpl(
            GoodsCarMapper goodsCarMapper,
            ShopInformationMapper shopInformationMapper,
            OrderFormMapper orderFormMapper,
            GoodsOfOrderFormMapper goodsOfOrderFormMapper,
            BoughtShopMapper boughtShopMapper) {
        this.goodsCarMapper = goodsCarMapper;
        this.shopInformationMapper = shopInformationMapper;
        this.orderFormMapper = orderFormMapper;
        this.goodsOfOrderFormMapper = goodsOfOrderFormMapper;
        this.boughtShopMapper = boughtShopMapper;
    }

    /**
     * 加入购物车。已有有效记录时累加数量，但不会超过当前库存。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addToCart(int uid, int sid) {
        ShopInformation product = shopInformationMapper.selectByPrimaryKey(sid);
        validatePurchasableProduct(product, uid, 1);

        GoodsCar existing = goodsCarMapper.selectByUidAndSidForUpdate(uid, sid);
        if (existing == null) {
            GoodsCar goodsCar = new GoodsCar();
            goodsCar.setUid(uid);
            goodsCar.setSid(sid);
            goodsCar.setQuantity(1);
            goodsCar.setDisplay(1);
            goodsCar.setModified(new Date());
            if (goodsCarMapper.insertSelective(goodsCar) != 1) {
                throw new BaseException(5001, "加入购物车失败");
            }
            return;
        }

        int nextQuantity = (existing.getQuantity() == null ? 0 : existing.getQuantity()) + 1;
        // 重新上架已有的软删除购物车记录。
        if (!Integer.valueOf(1).equals(existing.getDisplay())) {
            nextQuantity = 1;
        }
        validatePurchasableProduct(product, uid, nextQuantity);

        GoodsCar update = new GoodsCar();
        update.setId(existing.getId());
        update.setUid(uid);
        update.setQuantity(nextQuantity);
        update.setDisplay(1);
        update.setModified(new Date());
        if (goodsCarMapper.updateQuantityByUid(update) != 1) {
            throw new BaseException(5002, "更新购物车数量失败");
        }
    }

    /**
     * 更新购物车数量，并校验商品状态、归属和库存。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCartQuantity(int uid, int cartId, int quantity) {
        if (quantity < 1) {
            throw new BaseException(5003, "购买数量必须大于 0");
        }
        GoodsCar cart = goodsCarMapper.selectByUidAndIdForUpdate(uid, cartId);
        if (cart == null) {
            throw new BaseException(5004, "购物车记录不存在");
        }
        ShopInformation product = shopInformationMapper.selectByPrimaryKey(cart.getSid());
        validatePurchasableProduct(product, uid, quantity);

        GoodsCar update = new GoodsCar();
        update.setId(cartId);
        update.setUid(uid);
        update.setQuantity(quantity);
        update.setDisplay(1);
        update.setModified(new Date());
        if (goodsCarMapper.updateQuantityByUid(update) != 1) {
            throw new BaseException(5005, "更新购物车数量失败");
        }
    }

    /**
     * 从选中的购物车项创建订单。
     *
     * <p>执行顺序：校验并锁定购物车、创建处理中订单、原子扣库存、写明细和购买记录、
     * 清理购物车、最后将订单置为 CREATED。任一步失败均由同一个事务回滚。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public CheckoutResult checkout(int uid, List<Integer> cartIds, String address, String idempotencyKey) {
        if (uid <= 0) {
            throw new BaseException(4001, "请先登录");
        }
        if (address == null || address.trim().isEmpty()) {
            throw new BaseException(4002, "请选择收货或面交地址");
        }
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            throw new BaseException(4003, "缺少结算请求标识，请刷新页面后重试");
        }

        String requestKey = idempotencyKey.trim();
        if (requestKey.length() > 64) {
            throw new BaseException(4004, "结算请求标识过长");
        }

        // 页面重复点击或网络重试时，直接返回已经创建的订单。
        OrderForm completedOrder = orderFormMapper.selectByIdempotencyKey(requestKey);
        if (completedOrder != null) {
            ensureOrderOwner(completedOrder, uid);
            return toCheckoutResult(completedOrder);
        }

        List<Integer> normalizedIds = normalizeCartIds(cartIds);
        List<GoodsCar> carts = goodsCarMapper.selectByUidAndIdsForUpdate(uid, normalizedIds);
        if (carts.size() != normalizedIds.size()) {
            throw new BaseException(4005, "部分购物车商品不存在或已被移除");
        }

        Date now = new Date();
        OrderForm order = new OrderForm();
        order.setOrderNo(createOrderNo(now));
        order.setModified(now);
        order.setDisplay(1);
        order.setUid(uid);
        order.setAddress(address.trim());
        order.setContext("购物车结算");
        order.setStatus(ORDER_STATUS_PROCESSING);
        order.setTotalAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        order.setIdempotencyKey(requestKey);
        if (orderFormMapper.insertSelective(order) != 1 || order.getId() == null) {
            throw new BaseException(5006, "创建订单失败");
        }

        // 按 sid 排序后处理商品，降低并发结算时形成交叉锁顺序的概率。
        Collections.sort(carts, Comparator.comparing(GoodsCar::getSid));
        BigDecimal totalAmount = BigDecimal.ZERO;
        int itemCount = 0;
        for (GoodsCar cart : carts) {
            int quantity = cart.getQuantity() == null ? 0 : cart.getQuantity();
            ShopInformation product = shopInformationMapper.selectByPrimaryKey(cart.getSid());
            validatePurchasableProduct(product, uid, quantity);

            int affected = shopInformationMapper.decrementStock(cart.getSid(), quantity, uid);
            if (affected != 1) {
                throw new BaseException(4101, "“" + product.getName() + "”库存不足，请调整数量后重试");
            }

            BigDecimal subtotal = product.getPrice()
                    .multiply(BigDecimal.valueOf(quantity))
                    .setScale(2, RoundingMode.HALF_UP);
            totalAmount = totalAmount.add(subtotal).setScale(2, RoundingMode.HALF_UP);

            GoodsOfOrderForm detail = new GoodsOfOrderForm();
            detail.setOfid(order.getId());
            detail.setSid(product.getId());
            detail.setNameSnapshot(product.getName());
            detail.setPriceSnapshot(product.getPrice());
            detail.setQuantity(quantity);
            detail.setSubtotal(subtotal);
            detail.setModified(now);
            detail.setDisplay(1);
            if (goodsOfOrderFormMapper.insertSelective(detail) != 1) {
                throw new BaseException(5007, "写入订单明细失败");
            }

            BoughtShop boughtShop = new BoughtShop();
            boughtShop.setOfid(order.getId());
            boughtShop.setModified(now);
            boughtShop.setState(1);
            boughtShop.setUid(uid);
            boughtShop.setSid(product.getId());
            boughtShop.setQuantity(quantity);
            if (boughtShopMapper.insertSelective(boughtShop) != 1) {
                throw new BaseException(5008, "写入购买记录失败");
            }
            itemCount++;
        }

        if (goodsCarMapper.deactivateByUidAndIds(uid, normalizedIds) != normalizedIds.size()) {
            throw new BaseException(5009, "清理购物车失败");
        }

        order.setModified(new Date());
        order.setTotalAmount(totalAmount);
        order.setStatus(ORDER_STATUS_CREATED);
        if (orderFormMapper.updateByPrimaryKeySelective(order) != 1) {
            throw new BaseException(5010, "更新订单状态失败");
        }
        return toCheckoutResult(order, itemCount);
    }

    private void validatePurchasableProduct(ShopInformation product, int buyerUid, int quantity) {
        if (product == null || !Integer.valueOf(1).equals(product.getDisplay())) {
            throw new BaseException(4102, "商品不存在或已下架");
        }
        if (product.getUid() != null && product.getUid() == buyerUid) {
            throw new BaseException(4103, "不能购买自己发布的商品");
        }
        if (quantity < 1) {
            throw new BaseException(4104, "购买数量必须大于 0");
        }
        if (product.getQuantity() == null || product.getQuantity() < quantity) {
            throw new BaseException(4105, "“" + product.getName() + "”库存不足");
        }
    }

    private List<Integer> normalizeCartIds(List<Integer> cartIds) {
        if (cartIds == null || cartIds.isEmpty()) {
            throw new BaseException(4006, "请选择要结算的商品");
        }
        List<Integer> normalized = new ArrayList<Integer>(new LinkedHashSet<Integer>(cartIds));
        for (Integer cartId : normalized) {
            if (cartId == null || cartId <= 0) {
                throw new BaseException(4007, "购物车编号不合法");
            }
        }
        // 固定加锁顺序，减少同一用户重复提交时的死锁概率。
        Collections.sort(normalized);
        return normalized;
    }

    private String createOrderNo(Date now) {
        String timestamp = new SimpleDateFormat("yyyyMMddHHmmss").format(now);
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        return "C2C" + timestamp + suffix;
    }

    private void ensureOrderOwner(OrderForm order, int uid) {
        if (order.getUid() == null || order.getUid() != uid) {
            throw new BaseException(4008, "结算请求标识冲突");
        }
    }

    private CheckoutResult toCheckoutResult(OrderForm order) {
        return toCheckoutResult(order, 0);
    }

    private CheckoutResult toCheckoutResult(OrderForm order, int itemCount) {
        CheckoutResult result = new CheckoutResult();
        result.setOrderId(order.getId());
        result.setOrderNo(order.getOrderNo());
        result.setTotalAmount(order.getTotalAmount());
        result.setStatus(order.getStatus());
        result.setItemCount(itemCount);
        return result;
    }
}
