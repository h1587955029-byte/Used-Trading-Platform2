package com.wsk.controller;

import com.wsk.bean.CheckoutResult;
import com.wsk.error.BaseException;
import com.wsk.pojo.GoodsOfOrderForm;
import com.wsk.pojo.OrderForm;
import com.wsk.pojo.UserInformation;
import com.wsk.response.BaseResponse;
import com.wsk.service.GoodsOfOrderFormService;
import com.wsk.service.OrderApplicationService;
import com.wsk.service.OrderFormService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 购物车结算、订单列表和订单详情入口。
 */
@Controller
@Slf4j
public class CheckoutController {
    @Resource
    private OrderApplicationService orderApplicationService;
    @Resource
    private OrderFormService orderFormService;
    @Resource
    private GoodsOfOrderFormService goodsOfOrderFormService;

    @RequestMapping(value = "/updateCartQuantity.do", method = RequestMethod.POST)
    @ResponseBody
    public BaseResponse updateCartQuantity(
            HttpServletRequest request,
            @RequestParam int cartId,
            @RequestParam int quantity) {
        UserInformation user = (UserInformation) request.getSession().getAttribute("userInformation");
        if (user == null || user.getId() == null) {
            return new BaseResponse(2, "登录状态已失效，请重新登录");
        }
        try {
            orderApplicationService.updateCartQuantity(user.getId(), cartId, quantity);
            return BaseResponse.success("数量已更新");
        } catch (BaseException e) {
            return BaseResponse.fail(e.getMsg());
        }
    }

    /**
     * 接收购物车结算请求，并返回新订单摘要。
     */
    @RequestMapping(value = "/checkout.do", method = RequestMethod.POST)
    @ResponseBody
    public BaseResponse checkout(
            HttpServletRequest request,
            @RequestParam String cartIds,
            @RequestParam String address,
            @RequestParam String idempotencyKey) {
        UserInformation user = (UserInformation) request.getSession().getAttribute("userInformation");
        if (user == null || user.getId() == null) {
            return new BaseResponse(2, "登录状态已失效，请重新登录");
        }
        if (address == null || address.trim().isEmpty() || address.trim().length() > 255) {
            return BaseResponse.fail("请选择有效的面交地址");
        }

        try {
            List<Integer> parsedIds = parseCartIds(cartIds);
            CheckoutResult result = orderApplicationService.checkout(
                    user.getId(),
                    parsedIds,
                    address,
                    idempotencyKey);

            Map<String, Object> data = new HashMap<String, Object>();
            data.put("orderId", result.getOrderId());
            data.put("orderNo", result.getOrderNo());
            data.put("totalAmount", result.getTotalAmount());
            data.put("status", result.getStatus());
            data.put("itemCount", result.getItemCount());
            return BaseResponse.success("订单创建成功", data);
        } catch (BaseException e) {
            log.warn("结算失败: uid={}, reason={}", user.getId(), e.getMsg());
            return BaseResponse.fail(e.getMsg());
        } catch (DuplicateKeyException e) {
            log.warn("重复结算请求: uid={}", user.getId(), e);
            return BaseResponse.fail("订单正在处理，请前往“我的订单”查看结果");
        } catch (Exception e) {
            log.error("结算异常: uid={}", user.getId(), e);
            return BaseResponse.fail("订单创建失败，请稍后重试");
        }
    }

    /**
     * 展示当前用户最近创建的订单。
     */
    @RequestMapping(value = "/my_orders.do")
    public String myOrders(HttpServletRequest request, Model model) {
        UserInformation user = (UserInformation) request.getSession().getAttribute("userInformation");
        if (user == null || user.getId() == null) {
            return "redirect:/login.do";
        }
        model.addAttribute("userInformation", user);
        model.addAttribute("orders", orderFormService.selectByUid(user.getId(), 0));
        return "page/personal/my_orders";
    }

    /**
     * 校验订单归属后展示订单主表和商品明细。
     */
    @RequestMapping(value = "/order_detail.do")
    public String orderDetail(
            HttpServletRequest request,
            @RequestParam int orderId,
            Model model) {
        UserInformation user = (UserInformation) request.getSession().getAttribute("userInformation");
        if (user == null || user.getId() == null) {
            return "redirect:/login.do";
        }

        OrderForm order = orderFormService.selectByPrimaryKey(orderId);
        if (order == null || order.getUid() == null || !order.getUid().equals(user.getId())) {
            return "redirect:/my_orders.do";
        }

        List<GoodsOfOrderForm> lines = goodsOfOrderFormService.selectByOFid(orderId);
        model.addAttribute("userInformation", user);
        model.addAttribute("order", order);
        model.addAttribute("lines", lines);
        return "page/order_detail";
    }

    private List<Integer> parseCartIds(String cartIds) {
        LinkedHashSet<Integer> uniqueIds = new LinkedHashSet<Integer>();
        if (cartIds != null) {
            for (String value : cartIds.split(",")) {
                String trimmed = value.trim();
                if (!trimmed.isEmpty()) {
                    try {
                        uniqueIds.add(Integer.valueOf(trimmed));
                    } catch (NumberFormatException e) {
                        throw new BaseException(4007, "购物车编号不合法");
                    }
                }
            }
        }
        if (uniqueIds.isEmpty()) {
            throw new BaseException(4006, "请选择要结算的商品");
        }
        if (uniqueIds.size() > 50) {
            throw new BaseException(4009, "单次结算商品过多");
        }
        return new ArrayList<Integer>(uniqueIds);
    }
}
