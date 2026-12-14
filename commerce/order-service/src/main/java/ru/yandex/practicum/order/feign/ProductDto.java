package ru.yandex.practicum.order.feign;

import java.math.BigDecimal;

/**
 * Локальный DTO контракта product-service: только те поля,
 * которые нужны сценарию создания заказа. Не является копией
 * внутренней модели каталога и не связывает сервисы на уровне кода.
 */
public record ProductDto(

        Long id,

        String name,

        String description,

        BigDecimal price,

        Boolean active
) {
}
