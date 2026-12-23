package ru.yandex.practicum.gateway.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

import java.util.List;

/**
 * Gateway — публичная security-граница системы. Проверка пользователя и роли
 * происходит здесь, до передачи запроса во внутренний сервис.
 *
 * Gateway работает как stateless API-граница: клиенты (Web UI, Postman, curl)
 * передают логин и пароль через Basic Auth в каждом запросе. Форма входа,
 * logout и серверная сессия на Gateway отключены — это сценарии серверного
 * приложения, а не API-границы. CSRF отключён по той же причине: защита от
 * подделки запросов нужна там, где аутентификация хранится в cookie-сессии.
 *
 * Правила доступа повторяют матрицу маршрутов внешнего API:
 *  - preflight-запросы OPTIONS и Swagger/OpenAPI открыты всем;
 *  - чтение каталога, категорий и остатков — публичное;
 *  - оформление заказа и просмотр своих заказов — роль USER;
 *  - полный список заказов и изменяющие операции с товарами,
 *    категориями и остатками — роль ADMIN;
 *  - всё остальное закрыто даже для администратора: Gateway публикует
 *    только явно описанную поверхность API.
 *
 * Порядок правил важен: конкретные правила стоят выше общих, Spring Security
 * применяет первое подходящее.
 */
@Configuration
@EnableWebFluxSecurity
@EnableConfigurationProperties(AppSecurityProperties.class)
public class GatewaySecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(Customizer.withDefaults())
                .httpBasic(Customizer.withDefaults())
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                // Basic Auth приходит в каждом запросе, серверная сессия не нужна
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                .authorizeExchange(exchanges -> exchanges
                        // preflight-запросы браузера не несут учётных данных
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Swagger/OpenAPI-документация сервисов открыта
                        .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // публичная часть API: каталог, категории, остатки — только чтение
                        .pathMatchers(HttpMethod.GET,
                                "/api/products/**",
                                "/api/categories/**",
                                "/api/inventory/**").permitAll()
                        // полный список заказов — административное действие
                        .pathMatchers(HttpMethod.GET, "/api/orders").hasRole("ADMIN")
                        // пользовательские действия покупателя:
                        // /api/orders/* матчат один сегмент пути — и by-email, и {id}
                        .pathMatchers(HttpMethod.POST, "/api/orders/**").hasRole("USER")
                        .pathMatchers(HttpMethod.GET, "/api/orders/*").hasRole("USER")
                        // изменяющие операции с каталогом, категориями и остатками.
                        // GET-запросы сюда не попадают: они уже разрешены правилом выше
                        .pathMatchers("/api/products/**",
                                "/api/categories/**",
                                "/api/inventory/**").hasRole("ADMIN")
                        // неизвестные маршруты закрыты для всех, включая администратора
                        .anyExchange().denyAll()
                )
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public MapReactiveUserDetailsService userDetailsService(AppSecurityProperties properties,
                                                            PasswordEncoder passwordEncoder) {
        List<UserDetails> users = properties.getUsers().stream()
                .map(account -> User.builder()
                        .username(account.getUsername())
                        .password(passwordEncoder.encode(account.getPassword()))
                        .roles(account.getRoles().toArray(String[]::new))
                        .build())
                .toList();
        return new MapReactiveUserDetailsService(users);
    }
}
