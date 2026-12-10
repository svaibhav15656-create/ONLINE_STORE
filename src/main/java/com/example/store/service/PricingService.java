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

    private static final BigDecimal TAX_RATE = new BigDecimal("0.10");

    public BigDecimal calculateTotal(Order order, Coupon coupon) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderItem item : order.getItems()) {
            subtotal = subtotal.add(
                    item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
        }

        BigDecimal discount = discountFor(subtotal, coupon);
        BigDecimal taxable = subtotal.subtract(discount);
        BigDecimal tax = taxable.multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP);
        return taxable.add(tax);
    }

    private BigDecimal discountFor(BigDecimal subtotal, Coupon coupon) {
        if (coupon == null) {
            return BigDecimal.ZERO;
        }
        if (coupon.getDiscountType() == DiscountType.PERCENT) {
            return subtotal.multiply(coupon.getAmount())
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        return coupon.getAmount().min(subtotal);
    }
}