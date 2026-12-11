package ru.yandex.practicum.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.order.dto.CreateOrderRequest;
import ru.yandex.practicum.order.dto.OrderDto;
import ru.yandex.practicum.order.dto.OrderItemDto;
import ru.yandex.practicum.order.entity.OrderEntity;
import ru.yandex.practicum.order.entity.OrderItemEntity;
import ru.yandex.practicum.order.exception.NotFoundException;
import ru.yandex.practicum.order.repository.OrderRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private static final String STATUS_CREATED = "CREATED";

    private final OrderRepository orderRepository;

    @Transactional
    public OrderDto create(CreateOrderRequest request) {
        OrderEntity order = new OrderEntity();
        order.setCustomerName(request.customerName());
        order.setCustomerEmail(request.customerEmail());
        order.setStatus(STATUS_CREATED);
        order.setCreatedAt(LocalDateTime.now());

        // позиции — снимок товарных данных из запроса: название и цена могут
        // позже измениться в каталоге, но заказ хранит данные на момент оформления
        BigDecimal total = BigDecimal.ZERO;
        for (var itemRequest : request.items()) {
            OrderItemEntity item = new OrderItemEntity();
            item.setProductId(itemRequest.productId());
            item.setProductName(itemRequest.productName());
            item.setQuantity(itemRequest.quantity());
            item.setPrice(itemRequest.price());
            order.addItem(item);
            total = total.add(itemRequest.price()
                    .multiply(BigDecimal.valueOf(itemRequest.quantity())));
        }
        order.setTotalPrice(total);

        return toDto(orderRepository.save(order));
    }

    public OrderDto findById(Long id) {
        return toDto(orderRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Заказ с id=" + id + " не найден")));
    }

    public List<OrderDto> findAll() {
        return orderRepository.findAll().stream()
                .map(this::toDto)
                .toList();
    }

    public List<OrderDto> findByEmail(String email) {
        return orderRepository.findAllByCustomerEmail(email).stream()
                .map(this::toDto)
                .toList();
    }

    private OrderDto toDto(OrderEntity order) {
        List<OrderItemDto> items = order.getItems().stream()
                .map(item -> new OrderItemDto(
                        item.getId(),
                        item.getProductId(),
                        item.getProductName(),
                        item.getQuantity(),
                        item.getPrice()))
                .toList();
        return new OrderDto(
                order.getId(),
                order.getCustomerName(),
                order.getCustomerEmail(),
                order.getStatus(),
                order.getTotalPrice(),
                order.getStatusDetails(),
                order.getCreatedAt(),
                items
        );
    }
}
