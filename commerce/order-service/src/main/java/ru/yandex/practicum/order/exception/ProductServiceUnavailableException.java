package ru.yandex.practicum.order.exception;

/**
 * Техническая недоступность product-service: сервис не ответил,
 * вызов завершился таймаутом, вернулась серверная ошибка или
 * Circuit Breaker разомкнул цепь. Это не бизнес-отказ каталога —
 * для такого случая заказ может быть принят на проверку.
 */
public class ProductServiceUnavailableException extends RuntimeException {

    public ProductServiceUnavailableException(Long productId, Throwable cause) {
        super("Каталог товаров временно недоступен при запросе товара с id=" + productId, cause);
    }
}
