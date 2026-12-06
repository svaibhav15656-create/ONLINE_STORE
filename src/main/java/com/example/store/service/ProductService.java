package com.example.store.service;

import com.example.store.dto.Dtos.ProductDto;
import com.example.store.mapper.OrderMapper;
import com.example.store.repository.ProductRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ProductService {
    private final ProductRepository productRepository;
    private final OrderMapper mapper;

    public ProductService(ProductRepository productRepository, OrderMapper mapper) {
        this.productRepository = productRepository;
        this.mapper = mapper;
    }

    public List<ProductDto> listProducts() {
        return productRepository.findAll().stream().map(mapper::toProductDto).toList();
    }
}
