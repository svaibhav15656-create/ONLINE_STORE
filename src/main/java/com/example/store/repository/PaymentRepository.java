package com.example.store.repository;

import com.example.store.model.Payment;
import com.example.store.model.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    Optional<Payment> findFirstByOrderIdAndStatus(Long orderId, PaymentStatus status);
}
