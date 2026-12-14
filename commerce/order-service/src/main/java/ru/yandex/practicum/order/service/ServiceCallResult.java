package ru.yandex.practicum.order.service;

/**
 * Явный результат обращения к соседнему сервису. Не даёт смешать
 * успешный ответ, бизнес-отказ и техническую деградацию:
 * <ul>
 *     <li>{@link Success} — сервис ответил успешно, сценарий продолжается;</li>
 *     <li>{@link Failure} — осмысленный бизнес-отказ (товар не найден,
 *     нехватка остатка), заказ нужно отклонить;</li>
 *     <li>{@link Degraded} — техническая недоступность (таймаут, 5xx,
 *     открытый Circuit Breaker), заказ можно принять на проверку.</li>
 * </ul>
 */
public sealed interface ServiceCallResult<T> {

    record Success<T>(T value) implements ServiceCallResult<T> {
    }

    record Failure<T>(String message) implements ServiceCallResult<T> {
    }

    record Degraded<T>(String reason) implements ServiceCallResult<T> {
    }
}
