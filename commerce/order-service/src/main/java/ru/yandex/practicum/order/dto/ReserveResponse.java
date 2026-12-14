package ru.yandex.practicum.order.dto;

/**
 * Ответ inventory-service на резервирование и снятие резерва.
 * Соответствует контракту склада (ReserveResponse inventory-service).
 */
public record ReserveResponse(

        boolean success,

        Integer availableQuantity,

        String message
) {
}
