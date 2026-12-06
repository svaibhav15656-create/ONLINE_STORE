package com.example.store.repository;

import com.example.store.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {

    @Query("select distinct o from PurchaseOrder o left join fetch o.items i left join fetch i.product where o.id = :id")
    Optional<Order> findWithItemsById(@Param("id") Long id);

    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
}
