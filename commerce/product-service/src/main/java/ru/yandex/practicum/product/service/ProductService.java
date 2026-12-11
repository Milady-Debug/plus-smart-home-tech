package ru.yandex.practicum.product.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.product.dto.CreateProductRequest;
import ru.yandex.practicum.product.dto.ProductDto;
import ru.yandex.practicum.product.dto.UpdateProductRequest;
import ru.yandex.practicum.product.entity.Category;
import ru.yandex.practicum.product.entity.Product;
import ru.yandex.practicum.product.exception.NotFoundException;
import ru.yandex.practicum.product.repository.ProductRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryService categoryService;

    public List<ProductDto> findAllActive() {
        return productRepository.findAllByActiveTrue().stream()
                .map(this::toDto)
                .toList();
    }

    public ProductDto findById(Long id) {
        return toDto(getById(id));
    }

    public List<ProductDto> findByCategory(Long categoryId) {
        return productRepository.findAllByCategoryIdAndActiveTrue(categoryId).stream()
                .map(this::toDto)
                .toList();
    }

    public List<ProductDto> search(String query) {
        return productRepository.findAllByNameContainingIgnoreCaseAndActiveTrue(query).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ProductDto create(CreateProductRequest request) {
        Product product = new Product();
        product.setName(request.name());
        product.setDescription(request.description());
        product.setPrice(request.price());
        product.setImageUrl(request.imageUrl());
        product.setActive(true);
        if (request.categoryId() != null) {
            product.setCategory(categoryService.getById(request.categoryId()));
        }
        return toDto(productRepository.save(product));
    }

    @Transactional
    public ProductDto update(Long id, UpdateProductRequest request) {
        Product product = getById(id);
        // частичное обновление: меняем только переданные (не null) поля
        if (request.name() != null) {
            product.setName(request.name());
        }
        if (request.description() != null) {
            product.setDescription(request.description());
        }
        if (request.price() != null) {
            product.setPrice(request.price());
        }
        if (request.categoryId() != null) {
            product.setCategory(categoryService.getById(request.categoryId()));
        }
        if (request.imageUrl() != null) {
            product.setImageUrl(request.imageUrl());
        }
        if (request.active() != null) {
            product.setActive(request.active());
        }
        return toDto(productRepository.save(product));
    }

    private Product getById(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Товар с id=" + id + " не найден"));
    }

    private ProductDto toDto(Product product) {
        Category category = product.getCategory();
        return new ProductDto(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                category == null ? null : categoryService.toDto(category),
                product.getImageUrl(),
                product.getActive()
        );
    }
}
