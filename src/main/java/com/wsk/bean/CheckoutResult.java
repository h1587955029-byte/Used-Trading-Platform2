package com.wsk.bean;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 购物车结算成功后返回给前端的订单摘要。
 */
public class CheckoutResult implements Serializable {
    private Integer orderId;
    private String orderNo;
    private BigDecimal totalAmount;
    private String status;
    private int itemCount;

    public Integer getOrderId() {
        return orderId;
    }

    public void setOrderId(Integer orderId) {
        this.orderId = orderId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getItemCount() {
        return itemCount;
    }

    public void setItemCount(int itemCount) {
        this.itemCount = itemCount;
    }
}
