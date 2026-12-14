package com.example.store.service;

import com.example.store.dto.Dtos.*;
import com.example.store.exception.*;
import com.example.store.mapper.OrderMapper;
import com.example.store.model.*;
import com.example.store.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final CouponRepository couponRepository;
    private final PaymentRepository paymentRepository;
    private final PricingService pricingService;
    private final OrderMapper mapper;

    public OrderService(OrderRepository orderRepository, ProductRepository productRepository,
                        UserRepository userRepository, CouponRepository couponRepository,
                        PaymentRepository paymentRepository, PricingService pricingService,
                        OrderMapper mapper) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.couponRepository = couponRepository;
        this.paymentRepository = paymentRepository;
        this.pricingService = pricingService;
        this.mapper = mapper;
    }

    // ---------------------------------------------------------------- create
    @Transactional
    public OrderDto createOrder(Long userId, CreateOrderRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User " + userId + " not found"));
        Order order = new Order();
        order.setUser(user);
        for (ItemRequest line : request.items()) {
            Product product = productRepository.findByIdForUpdate(line.productId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product " + line.productId() + " not found"));
            if (product.getStock() < line.quantity()) {
                throw new InsufficientStockException("Not enough stock for " + product.getName());
            }
            confirmWithWarehouse(product);
            product.setStock(product.getStock() - line.quantity());
            order.addItem(new OrderItem(product, line.quantity(), product.getPrice()));
        }
        order.setTotal(pricingService.calculateTotal(order, null));
        return mapper.toDto(orderRepository.save(order));
    }

    // ------------------------------------------------------------------ read
    @Transactional(readOnly = true)
    public OrderDto getOrder(Long userId, Long orderId) {
        Order order = findOrder(orderId);
        checkOwner(order, userId);
        return mapper.toDto(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderDto> listMyOrders(Long userId, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, 50));
        int safePage = Math.max(0, page);
        Page<Order> result = orderRepository.findByUserId(userId,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
        List<OrderDto> content = result.getContent().stream().map(mapper::toDto).toList();
        return new PageResponse<>(content, safePage, safeSize,
                result.getTotalElements(), result.getTotalPages());
    }

    // ---------------------------------------------------------------- cancel
    @Transactional
    public OrderSummaryDto cancelOrder(Long userId, Long orderId) {
        Order order = findOrder(orderId);
        checkOwner(order, userId);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessException("Order is already cancelled");
        }
        for (OrderItem item : order.getItems()) {
            Product product = item.getProduct();
            product.setStock(product.getStock() + item.getQuantity());
            productRepository.save(product);
        }
        if (order.getStatus() == OrderStatus.PAID) {
            refund(order);
        }
        order.setStatus(OrderStatus.CANCELLED);
        return mapper.toSummary(orderRepository.save(order));
    }

    // ---------------------------------------------------------------- coupon
    @Transactional
    public OrderDto applyCoupon(Long userId, Long orderId, String code) {
        Order order = findOrder(orderId);
        checkOwner(order, userId);
        requirePending(order);
        if (order.getCouponCode() != null) {
            throw new BusinessException("A coupon is already applied to this order");
        }
        Coupon coupon = couponRepository.findByCodeIgnoreCase(code)
                .orElseThrow(() -> new ResourceNotFoundException("Coupon " + code + " not found"));
        order.setCouponCode(coupon.getCode());
        order.setTotal(pricingService.calculateTotal(order, coupon));
        return mapper.toDto(order);
    }

    // ------------------------------------------------------------ remove item
    @Transactional
    public OrderDto removeItem(Long userId, Long orderId, Long itemId) {
        Order order = findOrder(orderId);
        checkOwner(order, userId);
        requirePending(order);
        if (order.getItems().size() <= 1) {
            throw new BusinessException("An order must keep at least one item");
        }
        OrderItem item = order.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Item " + itemId + " not found in order " + orderId));
        Product product = item.getProduct();
        product.setStock(product.getStock() + item.getQuantity());
        order.getItems().remove(item);
        order.setTotal(pricingService.calculateTotal(order, currentCoupon(order)));
        return mapper.toDto(order);
    }

    // ------------------------------------------------------------------- pay
    @Transactional
    public PaymentDto payOrder(Long userId, Long orderId, PayRequest request) {
        Order order = findOrder(orderId);
        checkOwner(order, userId);
        requirePending(order);
        if (request.method() == PaymentMethod.CARD && "0000".equals(request.cardLast4())) {
            recordFailedAttempt(order.getId(), order.getTotal(), request.method());
            throw new PaymentDeclinedException("Card was declined");
        }
        Payment payment = new Payment(order, order.getTotal(), request.method(), PaymentStatus.PAID);
        paymentRepository.save(payment);
        order.setStatus(OrderStatus.PAID);
        return mapper.toPaymentDto(payment);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(Long orderId, BigDecimal amount, PaymentMethod method) {
        Order order = orderRepository.getReferenceById(orderId);
        paymentRepository.save(new Payment(order, amount, method, PaymentStatus.FAILED));
    }

    // --------------------------------------------------------------- helpers
    private Order findOrder(Long orderId) {
        return orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " not found"));
    }

    private void checkOwner(Order order, Long userId) {
        if (!order.getUser().getId().equals(userId)) {
            throw new ForbiddenException("You do not own order " + order.getId());
        }
    }

    private void requirePending(Order order) {
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new BusinessException("Order is " + order.getStatus() + ", not PENDING");
        }
    }

    private Coupon currentCoupon(Order order) {
        if (order.getCouponCode() == null) {
            return null;
        }
        return couponRepository.findByCodeIgnoreCase(order.getCouponCode()).orElse(null);
    }

    private void refund(Order order) {
        Payment payment = paymentRepository.findFirstByOrderIdAndStatus(order.getId(), PaymentStatus.PAID)
                .orElseThrow(() -> new BusinessException("No payment found to refund"));
        if (payment.getMethod() == PaymentMethod.CASH) {
            throw new BusinessException("Cash payments must be refunded at the counter");
        }
        payment.setStatus(PaymentStatus.REFUNDED);
        paymentRepository.save(payment);
    }

    private void confirmWithWarehouse(Product product) {
        try {
            Thread.sleep(150);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}