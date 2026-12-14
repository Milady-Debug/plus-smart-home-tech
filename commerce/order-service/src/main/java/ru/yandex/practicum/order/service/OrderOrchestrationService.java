package ru.yandex.practicum.order.service;

import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import ru.yandex.practicum.order.dto.CreateOrderRequest;
import ru.yandex.practicum.order.dto.OrderData;
import ru.yandex.practicum.order.dto.OrderDto;
import ru.yandex.practicum.order.dto.OrderItemRequest;
import ru.yandex.practicum.order.dto.ReserveRequest;
import ru.yandex.practicum.order.dto.ReserveResponse;
import ru.yandex.practicum.order.exception.OrderProcessingException;
import ru.yandex.practicum.order.feign.InventoryClient;
import ru.yandex.practicum.order.feign.ProductClient;
import ru.yandex.practicum.order.feign.ProductDto;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Оркестратор межсервисного сценария оформления заказа.
 * Выполняет внешние вызовы к product-service и inventory-service
 * вне DB-транзакции; сохранение заказа делегирует OrderService,
 * чтобы @Transactional сработал через Spring-прокси отдельного бина.
 */
@Service
@RequiredArgsConstructor
public class OrderOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(OrderOrchestrationService.class);

    private final OrderService orderService;
    private final ProductClient productClient;
    private final InventoryClient inventoryClient;

    public OrderDto createOrder(CreateOrderRequest request) {
        // 1. Суммарное количество по каждому productId: если один товар
        // встречается в заказе несколько раз, для склада это один резерв
        Map<Long, Integer> totalByProduct = new LinkedHashMap<>();
        for (OrderItemRequest item : request.items()) {
            totalByProduct.merge(item.productId(), item.quantity(), Integer::sum);
        }

        // 2. Данные товара запрашиваем один раз на productId в рамках
        // текущего заказа и переиспользуем для всех его позиций
        Map<Long, ProductDto> products = new HashMap<>();
        for (Long productId : totalByProduct.keySet()) {
            ProductDto product = getProduct(productId);
            if (!Boolean.TRUE.equals(product.active())) {
                throw new OrderProcessingException(
                        "Товар с id=" + productId + " снят с продажи");
            }
            products.put(productId, product);
        }

        // 3. Резервирование на складе. Если сценарий сорвётся после
        // успешного резерва, созданные резервы снимаются компенсацией
        List<ReserveRequest> reserved = new ArrayList<>();
        try {
            for (var entry : totalByProduct.entrySet()) {
                ReserveRequest reserveRequest = new ReserveRequest(entry.getKey(), entry.getValue());
                ReserveResponse response = reserveStock(reserveRequest);
                if (!response.success()) {
                    throw new OrderProcessingException(
                            "Недостаточно товара с id=" + entry.getKey() + " на складе");
                }
                reserved.add(reserveRequest);
            }

            // 4. Снимок товарных данных и сохранение заказа в своей базе
            return orderService.saveOrder(toOrderData(request, products));
        } catch (RuntimeException e) {
            releaseReservedQuietly(reserved);
            throw e;
        }
    }

    private OrderData toOrderData(CreateOrderRequest request, Map<Long, ProductDto> products) {
        List<OrderData.OrderItemData> items = new ArrayList<>();
        for (OrderItemRequest item : request.items()) {
            ProductDto product = products.get(item.productId());
            items.add(new OrderData.OrderItemData(
                    product.id(),
                    product.name(),
                    item.quantity(),
                    product.price()));
        }
        return new OrderData(request.customerName(), request.customerEmail(), items);
    }

    private ProductDto getProduct(Long productId) {
        try {
            return productClient.getProductById(productId);
        } catch (FeignException e) {
            throw mapProductException(e, productId);
        }
    }

    private ReserveResponse reserveStock(ReserveRequest request) {
        try {
            return inventoryClient.reserveStock(request);
        } catch (FeignException e) {
            throw mapInventoryException(e, request.productId());
        }
    }

    /**
     * Компенсация: снимает уже созданные резервы. Это не распределённая
     * транзакция, а обратное действие через публичный API склада.
     * Ошибку снятия резерва только логируем, чтобы не маскировать
     * исходную причину сбоя сценария.
     */
    private void releaseReservedQuietly(List<ReserveRequest> reserved) {
        for (ReserveRequest reserve : reserved) {
            try {
                inventoryClient.releaseStock(reserve);
            } catch (RuntimeException e) {
                log.warn("Не удалось снять резерв для товара с productId={}: {}",
                        reserve.productId(), e.getMessage());
            }
        }
    }

    private OrderProcessingException mapProductException(FeignException e, Long productId) {
        if (e.status() == 404) {
            return new OrderProcessingException("Товар с id=" + productId + " не найден");
        }
        log.warn("Ошибка при получении товара с id={}: статус {}", productId, e.status());
        return new OrderProcessingException("Не удалось получить данные товара с id=" + productId);
    }

    private OrderProcessingException mapInventoryException(FeignException e, Long productId) {
        if (e.status() == 404) {
            return new OrderProcessingException(
                    "Складская запись для товара с id=" + productId + " не найдена");
        }
        if (e.status() == 409) {
            return new OrderProcessingException(
                    "Недостаточно товара с id=" + productId + " на складе");
        }
        log.warn("Ошибка при резервировании товара с id={}: статус {}", productId, e.status());
        return new OrderProcessingException("Не удалось зарезервировать товар с id=" + productId);
    }
}
