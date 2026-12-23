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
import ru.yandex.practicum.order.exception.InventoryServiceUnavailableException;
import ru.yandex.practicum.order.exception.OrderProcessingException;
import ru.yandex.practicum.order.exception.ProductServiceUnavailableException;
import ru.yandex.practicum.order.feign.InventoryClient;
import ru.yandex.practicum.order.feign.ProductClient;
import ru.yandex.practicum.order.feign.ProductDto;

import java.math.BigDecimal;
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
 *
 * Сценарий различает три результата обращения к соседним сервисам:
 * успешный ответ (заказ продолжается), бизнес-отказ (заказ отклоняется)
 * и техническую деградацию (заказ принимается в статусе
 * PENDING_CONFIRMATION для последующей проверки).
 */
@Service
@RequiredArgsConstructor
public class OrderOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(OrderOrchestrationService.class);

    private static final String STATUS_CONFIRMED = "CONFIRMED";
    private static final String STATUS_PENDING_CONFIRMATION = "PENDING_CONFIRMATION";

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
        // текущего заказа и переиспользуем для всех его позиций.
        // При технической недоступности каталога сохраняем связь с товаром
        // через productId: техническое название и нулевая цена — данные
        // будут восстановлены при ручной проверке
        Map<Long, ProductDto> products = new HashMap<>();
        List<String> degradationReasons = new ArrayList<>();
        for (Long productId : totalByProduct.keySet()) {
            switch (getProduct(productId)) {
                case ServiceCallResult.Success<ProductDto> success -> {
                    ProductDto product = success.value();
                    if (!Boolean.TRUE.equals(product.active())) {
                        throw new OrderProcessingException(
                                "Товар с id=" + productId + " снят с продажи");
                    }
                    products.put(productId, product);
                }
                case ServiceCallResult.Failure<ProductDto> failure ->
                        throw new OrderProcessingException(failure.message());
                case ServiceCallResult.Degraded<ProductDto> degraded -> {
                    degradationReasons.add(degraded.reason());
                    products.put(productId, placeholderProduct(productId));
                }
            }
        }

        // 3. Резервирование на складе. Если данные каталога деградировали,
        // слепое резервирование бессмысленно: заказ и так уходит на проверку.
        // Если сценарий сорвётся после успешного резерва, созданные резервы
        // снимаются компенсацией
        List<ReserveRequest> reserved = new ArrayList<>();
        try {
            if (degradationReasons.isEmpty()) {
                reserveLoop:
                for (var entry : totalByProduct.entrySet()) {
                    ReserveRequest reserveRequest = new ReserveRequest(entry.getKey(), entry.getValue());
                    switch (reserveStock(reserveRequest)) {
                        case ServiceCallResult.Success<ReserveResponse> success -> {
                            if (!success.value().success()) {
                                throw new OrderProcessingException(
                                        "Недостаточно товара с id=" + entry.getKey() + " на складе");
                            }
                            reserved.add(reserveRequest);
                        }
                        case ServiceCallResult.Failure<ReserveResponse> failure ->
                                throw new OrderProcessingException(failure.message());
                        case ServiceCallResult.Degraded<ReserveResponse> degraded -> {
                            degradationReasons.add(degraded.reason());
                            break reserveLoop;
                        }
                    }
                }
            }

            // 4. Снимок товарных данных и сохранение заказа в своей базе.
            // При деградации заказ принимается на проверку, а не отклоняется
            boolean degraded = !degradationReasons.isEmpty();
            OrderData orderData = toOrderData(request, products, degraded, degradationReasons);
            return orderService.saveOrder(orderData);
        } catch (RuntimeException e) {
            releaseReservedQuietly(reserved);
            throw e;
        }
    }

    private OrderData toOrderData(CreateOrderRequest request,
                                  Map<Long, ProductDto> products,
                                  boolean degraded,
                                  List<String> degradationReasons) {
        List<OrderData.OrderItemData> items = new ArrayList<>();
        for (OrderItemRequest item : request.items()) {
            ProductDto product = products.get(item.productId());
            items.add(new OrderData.OrderItemData(
                    product.id(),
                    product.name(),
                    item.quantity(),
                    product.price()));
        }
        String status = degraded ? STATUS_PENDING_CONFIRMATION : STATUS_CONFIRMED;
        String statusDetails = degraded
                ? "Заказ требует ручной проверки: " + String.join("; ", degradationReasons)
                : null;
        return new OrderData(request.customerName(), request.customerEmail(),
                status, statusDetails, items);
    }

    private ServiceCallResult<ProductDto> getProduct(Long productId) {
        try {
            return new ServiceCallResult.Success<>(productClient.getProductById(productId));
        } catch (ProductServiceUnavailableException e) {
            return new ServiceCallResult.Degraded<>("каталог временно недоступен");
        } catch (FeignException e) {
            if (e.status() == 404) {
                return new ServiceCallResult.Failure<>("Товар с id=" + productId + " не найден");
            }
            log.warn("Ошибка при получении товара с id={}: статус {}", productId, e.status());
            return new ServiceCallResult.Degraded<>(
                    "каталог вернул ошибку при запросе товара с id=" + productId);
        }
    }

    private ServiceCallResult<ReserveResponse> reserveStock(ReserveRequest request) {
        Long productId = request.productId();
        try {
            return new ServiceCallResult.Success<>(inventoryClient.reserveStock(request));
        } catch (InventoryServiceUnavailableException e) {
            return new ServiceCallResult.Degraded<>(
                    "резервирование не подтверждено: склад временно недоступен");
        } catch (FeignException e) {
            if (e.status() == 404) {
                return new ServiceCallResult.Failure<>(
                        "Складская запись для товара с id=" + productId + " не найдена");
            }
            if (e.status() == 409) {
                return new ServiceCallResult.Failure<>(
                        "Недостаточно товара с id=" + productId + " на складе");
            }
            log.warn("Ошибка при резервировании товара с id={}: статус {}", productId, e.status());
            return new ServiceCallResult.Degraded<>(
                    "резервирование не подтверждено: склад вернул ошибку");
        }
    }

    /**
     * Компенсация: снимает уже созданные резервы. Это не распределённая
     * транзакция, а обратное действие через публичный API склада.
     * Ошибку снятия резерва только логируем, чтобы не маскировать
     * исходную причину сбоя сценария: по логам видно, что в системе
     * остался резерв, требующий отдельной проверки.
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

    private static ProductDto placeholderProduct(Long productId) {
        return new ProductDto(productId, "Товар #" + productId + " (ожидает проверки)",
                null, BigDecimal.ZERO, null);
    }
}
