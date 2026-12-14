package ru.yandex.practicum.order.exception;

/**
 * Техническая недоступность inventory-service: сервис не ответил,
 * вызов завершился таймаутом, вернулась серверная ошибка или
 * Circuit Breaker разомкнул цепь. Резервирование при этом не
 * подтверждено — заказ может быть принят только на проверку.
 */
public class InventoryServiceUnavailableException extends RuntimeException {

    public InventoryServiceUnavailableException(Long productId, Throwable cause) {
        super("Склад временно недоступен при операции с товаром с id=" + productId, cause);
    }
}
