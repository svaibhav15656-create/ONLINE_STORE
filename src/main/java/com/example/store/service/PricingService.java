package com.example.store.service;

import com.example.store.model.Coupon;
import com.example.store.model.DiscountType;
import com.example.store.model.Order;
import com.example.store.model.OrderItem;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class PricingService {

    private static final double TAX_RATE = 0.10;

    public BigDecimal calculateTotal(Order order, Coupon coupon) {
        double subtotal = 0;
        for (OrderItem item : order.getItems()) {
            subtotal += item.getUnitPrice().doubleValue() * item.getQuantity();
        }
        double total = subtotal + subtotal * TAX_RATE;
        if (coupon != null) {
            double amount = coupon.getAmount().doubleValue();
            total = coupon.getDiscountType() == DiscountType.PERCENT
                    ? total - total * amount / 100
                    : total - amount;
        }
        return BigDecimal.valueOf(Math.max(total, 0)).setScale(2, RoundingMode.DOWN);
    }
}
