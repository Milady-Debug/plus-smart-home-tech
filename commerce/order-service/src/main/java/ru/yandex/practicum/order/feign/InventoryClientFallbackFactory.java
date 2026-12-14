package ru.yandex.practicum.order.feign;

import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;
import ru.yandex.practicum.order.dto.ReserveRequest;
import ru.yandex.practicum.order.dto.ReserveResponse;
import ru.yandex.practicum.order.exception.InventoryServiceUnavailableException;

/**
 * Резервный путь для вызовов склада. Fallback не подменяет ответ склада
 * успешным результатом: резервирование не считается выполненным.
 * Бизнес-ответы (404 — нет складской записи, 409 — нехватка товара)
 * пробрасываются как есть, чтобы не маскироваться под деградацию.
 */
@Component
public class InventoryClientFallbackFactory implements FallbackFactory<InventoryClient> {

    private static final Logger log = LoggerFactory.getLogger(InventoryClientFallbackFactory.class);

    @Override
    public InventoryClient create(Throwable cause) {
        return new InventoryClient() {

            @Override
            public ReserveResponse reserveStock(ReserveRequest request) {
                rethrowIfBusinessFailure(cause);
                log.warn("inventory-service недоступен при резервировании товара id={}",
                        request.productId(), cause);
                throw new InventoryServiceUnavailableException(request.productId(), cause);
            }

            @Override
            public ReserveResponse releaseStock(ReserveRequest request) {
                rethrowIfBusinessFailure(cause);
                log.warn("inventory-service недоступен при снятии резерва товара id={}",
                        request.productId(), cause);
                throw new InventoryServiceUnavailableException(request.productId(), cause);
            }
        };
    }

    private static void rethrowIfBusinessFailure(Throwable cause) {
        if (cause instanceof FeignException feignException
                && (feignException.status() == 404 || feignException.status() == 409)) {
            throw feignException;
        }
    }
}
