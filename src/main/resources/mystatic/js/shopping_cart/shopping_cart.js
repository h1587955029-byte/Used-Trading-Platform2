/**
 * 购物车页面交互。
 *
 * 数量调整会同步到后端；结算成功后进入订单详情页。
 */
$(function () {
    var selectedAddressId = null;
    var checkoutToken = createCheckoutToken();

    calSum();

    $('.shipping_address').click(function () {
        var id = $(this).attr('id');
        $('.shipping_address').each(function () {
            if ($(this).attr('id') === id) {
                $(this).css({"border-color": "slateblue"});
                selectedAddressId = id;
            } else {
                $(this).css({"border-color": "rgba(0,0,0,0.1)"});
            }
        });
    });

    $('span.minus').click(function () {
        var numberNode = $(this).siblings(".number");
        var current = parseInt(numberNode.text(), 10);
        if (current <= 1) {
            return;
        }
        updateQuantity($(this).closest('tr'), current - 1, numberNode);
    });

    $('span.add').click(function () {
        var numberNode = $(this).siblings(".number");
        var current = parseInt(numberNode.text(), 10);
        var stock = parseInt($(this).closest('tr').attr('data-stock'), 10);
        if (stock > 0 && current >= stock) {
            alert('已达到该商品的可购买库存');
            return;
        }
        updateQuantity($(this).closest('tr'), current + 1, numberNode);
    });

    $('.table_content td.input_checkbox input').change(function () {
        calSum();
    });

    $('#all').change(function () {
        if ($(this).is(":checked")) {
            $("input[name='checkbox']").attr("checked", "checked");
        } else {
            $("input[name='checkbox']").removeAttr("checked");
        }
        calSum();
    });

    $('.deleteShopCar').click(function () {
        if (!confirm('确定删除该商品？')) {
            return;
        }
        var id = $(this).attr('value');
        var sid = $(this).parent().siblings(".show_img").children().attr("value");
        $.ajax({
            url: 'deleteShopCar.do',
            dataType: 'JSON',
            type: 'post',
            data: {id: id, sid: sid},
            success: function (data) {
                if (data.result === 2) {
                    alert('您还没有登录，请先登录');
                }
                if (data.result === 1) {
                    window.location.href = 'shopping_cart.do';
                }
            }
        });
    });

    $('.pay_button').click(function () {
        var selectedRows = $('.cart_content table tr.table_content').filter(function () {
            return $(this).find("td.input_checkbox input[name='checkbox']").is(":checked");
        });
        if (selectedRows.length === 0) {
            alert('请选择要结算的商品');
            return;
        }

        var address = selectedAddress();
        if (!address) {
            alert('请选择面交地址');
            return;
        }

        var cartIds = [];
        selectedRows.each(function () {
            cartIds.push($(this).attr('data-cart-id'));
        });

        var button = $(this);
        button.attr('disabled', 'disabled').text('提交中...');
        $.ajax({
            url: 'checkout.do',
            dataType: 'JSON',
            type: 'post',
            data: {
                cartIds: cartIds.join(','),
                address: address,
                idempotencyKey: checkoutToken
            },
            success: function (data) {
                if (data.result === 2) {
                    alert(data.msg || '请先登录');
                    window.location.href = 'login.do';
                    return;
                }
                if (data.result === 1 && data.data) {
                    window.location.href = 'order_detail.do?orderId=' + data.data.orderId;
                    return;
                }
                alert(data.msg || '结算失败，请稍后重试');
                enableCheckoutButton(button);
            },
            error: function () {
                alert('网络异常，请稍后重试');
                enableCheckoutButton(button);
            }
        });
    });

    function updateQuantity(row, quantity, numberNode) {
        var cartId = row.attr('data-cart-id');
        $.ajax({
            url: 'updateCartQuantity.do',
            dataType: 'JSON',
            type: 'post',
            data: {cartId: cartId, quantity: quantity},
            success: function (data) {
                if (data.result !== 1) {
                    alert(data.msg || '数量更新失败');
                    return;
                }
                numberNode.text(quantity);
                var price = parseFloat(row.attr('data-price'));
                row.children('.per_sum').children('span').html(returnFloat(price * quantity));
                calSum();
            }
        });
    }

    function selectedAddress() {
        var target = selectedAddressId
            ? $('#' + selectedAddressId)
            : $('.shipping_address').first();
        if (target.length === 0) {
            return '';
        }
        return [
            target.find('.name_info').text(),
            target.find('.address_info').text(),
            target.find('.phone_info').text()
        ].join(' / ');
    }

    function calSum() {
        var sum = 0;
        $('.cart_content table tr.table_content').each(function () {
            if ($(this).children("td.input_checkbox").children("input").is(":checked")) {
                sum += parseFloat($(this).children(".per_sum").children("span").html());
            }
        });
        $('.end_pay').children(".all_sum").children("span").html(returnFloat(sum));
    }

    function returnFloat(value) {
        return parseFloat(value).toFixed(2);
    }

    function createCheckoutToken() {
        return 'checkout-' + new Date().getTime() + '-' + Math.floor(Math.random() * 1000000000);
    }

    function enableCheckoutButton(button) {
        button.removeAttr('disabled').text('结算');
    }
});
