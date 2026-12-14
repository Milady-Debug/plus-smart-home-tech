package ru.yandex.practicum.order.dto;

/**
 * Клиентская сторона контракта склада: что order-service отправляет
 * inventory-service для резервирования и снятия резерва.
 */
public record ReserveRequest(

        Long productId,

        Integer quantity
) {
}
