package com.example.store.mapper;

import com.example.store.dto.Dtos.*;
import com.example.store.model.*;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderMapper {

    public OrderDto toDto(Order order) {
        List<OrderItemDto> items = order.getItems().stream()
                .map(i -> new OrderItemDto(i.getId(), i.getProduct().getId(), i.getProduct().getName(),
                        i.getQuantity(), i.getUnitPrice()))
                .toList();
        List<PaymentDto> payments = order.getPayments().stream().map(this::toPaymentDto).toList();
        return new OrderDto(order.getId(), order.getStatus().name(), order.getTotal(),
                order.getCouponCode(), items, payments);
    }

    public OrderSummaryDto toSummary(Order order) {
        return new OrderSummaryDto(order.getId(), order.getStatus().name(), order.getTotal());
    }

    public PaymentDto toPaymentDto(Payment p) {
        return new PaymentDto(p.getId(), p.getAmount(), p.getMethod().name(), p.getStatus().name());
    }

    public ProductDto toProductDto(Product p) {
        return new ProductDto(p.getId(), p.getName(), p.getPrice(), p.getStock());
    }
}
