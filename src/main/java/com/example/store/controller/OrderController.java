package com.example.store.controller;

import com.example.store.dto.Dtos.*;
import com.example.store.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final String USER_HEADER = "X-User-Id";

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderDto create(@RequestHeader(USER_HEADER) Long userId,
                           @Valid @RequestBody CreateOrderRequest request) {
        return orderService.createOrder(userId, request);
    }

    @GetMapping("/{id}")
    public OrderDto get(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id) {
        return orderService.getOrder(userId, id);
    }

    @GetMapping
    public PageResponse<OrderDto> list(@RequestHeader(USER_HEADER) Long userId,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "2") int size) {
        return orderService.listMyOrders(userId, page, size);
    }

    @PostMapping("/{id}/cancel")
    public OrderSummaryDto cancel(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id) {
        return orderService.cancelOrder(userId, id);
    }

    @PostMapping("/{id}/coupon")
    public OrderDto applyCoupon(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id,
                                @Valid @RequestBody CouponRequest request) {
        return orderService.applyCoupon(userId, id, request.code());
    }

    @PostMapping("/{id}/pay")
    public PaymentDto pay(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id,
                          @Valid @RequestBody PayRequest request) {
        return orderService.payOrder(userId, id, request);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    public OrderDto removeItem(@RequestHeader(USER_HEADER) Long userId, @PathVariable Long id,
                               @PathVariable Long itemId) {
        return orderService.removeItem(userId, id, itemId);
    }
}
