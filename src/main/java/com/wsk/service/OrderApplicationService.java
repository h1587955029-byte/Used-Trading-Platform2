package com.wsk.service;

import com.wsk.bean.CheckoutResult;

import java.util.List;

/**
 * 订单应用服务负责购物车与订单之间的跨表业务编排。
 */
public interface OrderApplicationService {
    void addToCart(int uid, int sid);

    void updateCartQuantity(int uid, int cartId, int quantity);

    CheckoutResult checkout(int uid, List<Integer> cartIds, String address, String idempotencyKey);
}
