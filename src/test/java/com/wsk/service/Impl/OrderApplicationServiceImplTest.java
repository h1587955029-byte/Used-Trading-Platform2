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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 订单应用服务单元测试。
 *
 * <p>测试代替 Mapper 保存内存状态，覆盖成功结算、幂等重试、
 * 库存不足和越权购买等关键业务分支。</p>
 */
public class OrderApplicationServiceImplTest {
    private FakeStore store;
    private OrderApplicationServiceImpl service;

    @BeforeEach
    public void setUp() {
        store = new FakeStore();
        service = new OrderApplicationServiceImpl(
                store.goodsCarMapper(),
                store.shopInformationMapper(),
                store.orderFormMapper(),
                store.goodsOfOrderFormMapper(),
                store.boughtShopMapper());
    }

    @Test
    public void checkoutCreatesOrderAndDeductsStock() {
        store.addProduct(10, 20, "算法导论", "70.00", 5);
        store.addCart(1, 100, 10, 2);

        CheckoutResult result = service.checkout(
                100,
                Collections.singletonList(1),
                "图书馆门口 / 188****1111",
                "checkout-token-1");

        assertNotNull(result.getOrderId());
        assertEquals("140.00", result.getTotalAmount().toPlainString());
        assertEquals("CREATED", result.getStatus());
        assertEquals(3, store.product.getQuantity().intValue());
        assertEquals(0, store.cart.getDisplay().intValue());
        assertEquals(1, store.details.size());
        assertEquals(1, store.boughtShops.size());
        assertEquals("70.00", store.details.get(0).getPriceSnapshot().toPlainString());
        assertEquals("140.00", store.details.get(0).getSubtotal().toPlainString());
    }

    @Test
    public void checkoutRetryReturnsExistingOrder() {
        store.addProduct(10, 20, "算法导论", "70.00", 5);
        store.addCart(1, 100, 10, 1);

        CheckoutResult first = service.checkout(
                100, Collections.singletonList(1), "图书馆门口", "same-token");
        CheckoutResult second = service.checkout(
                100, Collections.singletonList(1), "图书馆门口", "same-token");

        assertEquals(first.getOrderId(), second.getOrderId());
        assertEquals(4, store.product.getQuantity().intValue());
        assertEquals(1, store.orders.size());
    }

    @Test
    public void updateCartQuantityKeepsCartVisible() {
        store.addProduct(10, 20, "算法导论", "70.00", 5);
        store.addCart(1, 100, 10, 1);

        service.updateCartQuantity(100, 1, 3);

        assertEquals(3, store.cart.getQuantity().intValue());
        assertEquals(1, store.cart.getDisplay().intValue());
    }

    @Test
    public void checkoutRejectsProductWhenStockIsInsufficient() {
        store.addProduct(10, 20, "算法导论", "70.00", 1);
        store.addCart(1, 100, 10, 2);

        try {
            service.checkout(
                    100,
                    Collections.singletonList(1),
                    "图书馆门口",
                    "checkout-token-2");
            fail("库存不足时应抛出业务异常");
        } catch (BaseException e) {
            assertEquals(4105, e.getCode());
            assertEquals("“算法导论”库存不足", e.getMsg());
            assertEquals(1, store.product.getQuantity().intValue());
            assertEquals(1, store.cart.getDisplay().intValue());
            assertEquals(0, store.details.size());
            assertEquals(0, store.boughtShops.size());
        }
    }

    @Test
    public void checkoutRejectsBuyingOwnProduct() {
        store.addProduct(10, 100, "自己的商品", "10.00", 3);
        store.addCart(1, 100, 10, 1);

        try {
            service.checkout(
                    100,
                    Collections.singletonList(1),
                    "图书馆门口",
                    "checkout-token-3");
            fail("购买自己的商品时应抛出业务异常");
        } catch (BaseException e) {
            assertEquals(4103, e.getCode());
            assertEquals(3, store.product.getQuantity().intValue());
        }
    }

    private static final class FakeStore {
        private ShopInformation product;
        private GoodsCar cart;
        private final List<OrderForm> orders = new ArrayList<OrderForm>();
        private final List<GoodsOfOrderForm> details = new ArrayList<GoodsOfOrderForm>();
        private final List<BoughtShop> boughtShops = new ArrayList<BoughtShop>();

        private void addProduct(int id, int uid, String name, String price, int quantity) {
            product = new ShopInformation();
            product.setId(id);
            product.setUid(uid);
            product.setName(name);
            product.setPrice(new BigDecimal(price));
            product.setQuantity(quantity);
            product.setDisplay(1);
            product.setSales(0);
        }

        private void addCart(int id, int uid, int sid, int quantity) {
            cart = new GoodsCar();
            cart.setId(id);
            cart.setUid(uid);
            cart.setSid(sid);
            cart.setQuantity(quantity);
            cart.setDisplay(1);
            cart.setModified(new Date());
        }

        private GoodsCarMapper goodsCarMapper() {
            return proxy(GoodsCarMapper.class, (method, args) -> {
                String name = method.getName();
                if ("selectByUidAndSidForUpdate".equals(name)) {
                    return matches(cart, (Integer) args[0], (Integer) args[1]) ? cart : null;
                }
                if ("selectByUidAndIdForUpdate".equals(name)) {
                    return cart != null && cart.getId().equals(args[1]) ? cart : null;
                }
                if ("selectByUidAndIdsForUpdate".equals(name)) {
                    return Collections.singletonList(cart);
                }
                if ("updateQuantityByUid".equals(name)) {
                    GoodsCar update = (GoodsCar) args[0];
                    cart.setQuantity(update.getQuantity());
                    cart.setDisplay(update.getDisplay());
                    return 1;
                }
                if ("deactivateByUidAndIds".equals(name)) {
                    cart.setDisplay(0);
                    return 1;
                }
                if ("insertSelective".equals(name) || "insert".equals(name)) {
                    cart = (GoodsCar) args[0];
                    return 1;
                }
                return defaultValue(method.getReturnType());
            });
        }

        private ShopInformationMapper shopInformationMapper() {
            return proxy(ShopInformationMapper.class, (method, args) -> {
                if ("selectByPrimaryKey".equals(method.getName())) {
                    return product;
                }
                if ("decrementStock".equals(method.getName())) {
                    int quantity = (Integer) args[1];
                    int buyerUid = (Integer) args[2];
                    if (product.getQuantity() >= quantity && product.getUid() != buyerUid) {
                        product.setQuantity(product.getQuantity() - quantity);
                        product.setSales(product.getSales() + quantity);
                        return 1;
                    }
                    return 0;
                }
                return defaultValue(method.getReturnType());
            });
        }

        private OrderFormMapper orderFormMapper() {
            return proxy(OrderFormMapper.class, (method, args) -> {
                if ("selectByIdempotencyKey".equals(method.getName())) {
                    for (OrderForm order : orders) {
                        if (order.getIdempotencyKey().equals(args[0])) {
                            return order;
                        }
                    }
                    return null;
                }
                if ("insertSelective".equals(method.getName())) {
                    OrderForm order = (OrderForm) args[0];
                    order.setId(orders.size() + 1);
                    orders.add(order);
                    return 1;
                }
                if ("updateByPrimaryKeySelective".equals(method.getName())) {
                    OrderForm update = (OrderForm) args[0];
                    orders.set(update.getId() - 1, update);
                    return 1;
                }
                return defaultValue(method.getReturnType());
            });
        }

        private GoodsOfOrderFormMapper goodsOfOrderFormMapper() {
            return proxy(GoodsOfOrderFormMapper.class, (method, args) -> {
                if ("insertSelective".equals(method.getName())) {
                    details.add((GoodsOfOrderForm) args[0]);
                    return 1;
                }
                return defaultValue(method.getReturnType());
            });
        }

        private BoughtShopMapper boughtShopMapper() {
            return proxy(BoughtShopMapper.class, (method, args) -> {
                if ("insertSelective".equals(method.getName())) {
                    boughtShops.add((BoughtShop) args[0]);
                    return 1;
                }
                return defaultValue(method.getReturnType());
            });
        }

        private boolean matches(GoodsCar candidate, int uid, int sid) {
            return candidate != null
                    && candidate.getUid() == uid
                    && candidate.getSid() == sid;
        }

        @SuppressWarnings("unchecked")
        private static <T> T proxy(Class<T> type, Handler handler) {
            return (T) Proxy.newProxyInstance(
                    type.getClassLoader(),
                    new Class[]{type},
                    (proxy, method, args) -> {
                        if ("toString".equals(method.getName())) {
                            return type.getSimpleName() + "Proxy";
                        }
                        return handler.invoke(method, args == null ? new Object[0] : args);
                    });
        }

        private static Object defaultValue(Class<?> type) {
            if (type == boolean.class) {
                return false;
            }
            if (type == int.class) {
                return 0;
            }
            if (type == long.class) {
                return 0L;
            }
            return null;
        }

        private interface Handler {
            Object invoke(java.lang.reflect.Method method, Object[] args) throws Throwable;
        }
    }
}
