package ru.yandex.practicum.order.config;

import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

@Configuration
public class FeignRequestIdConfig {

    /**
     * Пробрасывает технический заголовок X-Request-Id во все исходящие
     * Feign-запросы. Если входящий запрос уже содержит идентификатор,
     * он передаётся дальше, иначе создаётся новый — так цепочку
     * межсервисных вызовов можно связать в логах.
     */
    @Bean
    public RequestInterceptor requestIdInterceptor() {
        return template -> template.header("X-Request-Id", getCurrentRequestId());
    }

    private String getCurrentRequestId() {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

        if (attributes == null) {
            return UUID.randomUUID().toString();
        }

        HttpServletRequest request = attributes.getRequest();
        String requestId = request.getHeader("X-Request-Id");

        if (requestId == null || requestId.isBlank()) {
            return UUID.randomUUID().toString();
        }

        return requestId;
    }
}
