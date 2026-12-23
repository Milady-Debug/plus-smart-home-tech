package ru.yandex.practicum.order.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Данные для сохранения заказа в базе order-service.
 * Формируется оркестратором после вызовов product-service
 * и inventory-service: содержит снимок товарных данных
 * на момент оформления заказа.
 *
 * status — CONFIRMED для полностью подтверждённого заказа или
 * PENDING_CONFIRMATION, если часть проверок не удалась из-за
 * технической недоступности соседнего сервиса; statusDetails
 * в этом случае содержит пояснение для ручной проверки.
 */
public record OrderData(

        String customerName,

        String customerEmail,

        String status,

        String statusDetails,

        List<OrderItemData> items
) {
    public record OrderItemData(

            Long productId,

            String productName,

            Integer quantity,

            BigDecimal price
    ) {
    }
}
