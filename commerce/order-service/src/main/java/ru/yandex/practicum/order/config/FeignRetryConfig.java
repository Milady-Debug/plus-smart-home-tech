package ru.yandex.practicum.order.config;

import feign.Retryer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FeignRetryConfig {

    /**
     * Повтор коротких технических сбоев при обращении к соседним сервисам.
     * Если вызов попал на умерший экземпляр (Eureka ещё не успела исключить
     * его из реестра), повторная попытка уходит на другой экземпляр через
     * LoadBalancer. Retryer срабатывает только на RetryableException
     * (соединение, таймаут): бизнес-ответы 404/409 не повторяются и
     * не превращаются в деградацию. Если все попытки исчерпаны,
     * срабатывает fallback — это уже устойчивая недоступность.
     */
    @Bean
    public Retryer feignRetryer() {
        return new Retryer.Default(100, 500, 3);
    }
}
