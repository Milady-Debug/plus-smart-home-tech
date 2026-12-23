package ru.yandex.practicum.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.order.dto.OrderData;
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

    private final OrderRepository orderRepository;

    /**
     * Сохраняет заказ в базе order-service. Вызывается оркестратором
     * уже после всех удалённых вызовов, чтобы HTTP-запросы к соседним
     * сервисам не выполнялись внутри открытой DB-транзакции.
     * Статус определяет оркестратор: CONFIRMED, если товар проверен
     * в каталоге и зарезервирован на складе, или PENDING_CONFIRMATION
     * при технической деградации соседних сервисов.
     */
    @Transactional
    public OrderDto saveOrder(OrderData data) {
        OrderEntity order = new OrderEntity();
        order.setCustomerName(data.customerName());
        order.setCustomerEmail(data.customerEmail());
        order.setStatus(data.status());
        order.setStatusDetails(data.statusDetails());
        order.setCreatedAt(LocalDateTime.now());

        // позиции — снимок товарных данных на момент оформления:
        // название и цена могут позже измениться в каталоге,
        // но заказ хранит историю покупки
        BigDecimal total = BigDecimal.ZERO;
        for (var itemData : data.items()) {
            OrderItemEntity item = new OrderItemEntity();
            item.setProductId(itemData.productId());
            item.setProductName(itemData.productName());
            item.setQuantity(itemData.quantity());
            item.setPrice(itemData.price());
            order.addItem(item);
            total = total.add(itemData.price()
                    .multiply(BigDecimal.valueOf(itemData.quantity())));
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
