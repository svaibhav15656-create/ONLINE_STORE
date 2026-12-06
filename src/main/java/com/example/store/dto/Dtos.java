package com.example.store.dto;

import com.example.store.model.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class Dtos {
    private Dtos() {}

    // ----- requests -----
    public record ItemRequest(@NotNull Long productId, @Min(1) @Max(100) int quantity) {}
    public record CreateOrderRequest(@NotEmpty @Valid List<ItemRequest> items) {}
    public record CouponRequest(@NotBlank String code) {}
    public record PayRequest(@NotNull PaymentMethod method, @Pattern(regexp = "\\d{4}") String cardLast4) {}

    // ----- responses -----
    public record ProductDto(Long id, String name, BigDecimal price, int stock) {}
    public record OrderItemDto(Long id, Long productId, String productName, int quantity, BigDecimal unitPrice) {}
    public record PaymentDto(Long id, BigDecimal amount, String method, String status) {}
    public record OrderDto(Long id, String status, BigDecimal total, String couponCode,
                           List<OrderItemDto> items, List<PaymentDto> payments) {}
    public record OrderSummaryDto(Long id, String status, BigDecimal total) {}
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {}
    public record ApiError(int status, String message, Instant timestamp) {}
}
