package ru.yandex.practicum.order.exception;

/**
 * Ошибка бизнес-сценария оформления заказа: товар не найден или снят
 * с продажи, складская запись отсутствует, товара недостаточно,
 * соседний сервис не смог обработать запрос. Обрабатывается
 * глобальным обработчиком как 422 Unprocessable Entity.
 */
public class OrderProcessingException extends RuntimeException {

    public OrderProcessingException(String message) {
        super(message);
    }
}
