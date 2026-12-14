package ru.yandex.practicum.order.service;

import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.yandex.practicum.order.dto.CreateOrderRequest;
import ru.yandex.practicum.order.dto.OrderData;
import ru.yandex.practicum.order.dto.OrderItemRequest;
import ru.yandex.practicum.order.dto.ReserveRequest;
import ru.yandex.practicum.order.dto.ReserveResponse;
import ru.yandex.practicum.order.exception.OrderProcessingException;
import ru.yandex.practicum.order.feign.InventoryClient;
import ru.yandex.practicum.order.feign.ProductClient;
import ru.yandex.practicum.order.feign.ProductDto;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderOrchestrationServiceTest {

    @Mock
    private OrderService orderService;

    @Mock
    private ProductClient productClient;

    @Mock
    private InventoryClient inventoryClient;

    @InjectMocks
    private OrderOrchestrationService orchestrationService;

    private ProductDto activeProduct;

    @BeforeEach
    void setUp() {
        activeProduct = new ProductDto(1L, "Умная лампа", "Лампа с Wi-Fi",
                new BigDecimal("199.90"), true);
    }

    @Test
    void createOrder_success_reservesAndSavesConfirmedOrder() {
        CreateOrderRequest request = request(new OrderItemRequest(1L, 2));
        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(inventoryClient.reserveStock(any())).thenReturn(okReserve());

        orchestrationService.createOrder(request);

        verify(inventoryClient).reserveStock(new ReserveRequest(1L, 2));
        ArgumentCaptor<OrderData> captor = ArgumentCaptor.forClass(OrderData.class);
        verify(orderService).saveOrder(captor.capture());
        OrderData.OrderItemData item = captor.getValue().items().get(0);
        // снимок товарных данных из каталога, а не из запроса клиента
        assertEquals("Умная лампа", item.productName());
        assertEquals(new BigDecimal("199.90"), item.price());
        assertEquals(2, item.quantity());
    }

    @Test
    void createOrder_duplicateProductId_fetchesOnceAndReservesTotalQuantity() {
        CreateOrderRequest request = request(
                new OrderItemRequest(1L, 2),
                new OrderItemRequest(1L, 1));
        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(inventoryClient.reserveStock(any())).thenReturn(okReserve());

        orchestrationService.createOrder(request);

        // товар запрошен один раз, резерв — один на суммарное количество
        verify(productClient, times(1)).getProductById(1L);
        verify(inventoryClient, times(1)).reserveStock(new ReserveRequest(1L, 3));
    }

    @Test
    void createOrder_inactiveProduct_rejectsWithoutReserving() {
        ProductDto inactive = new ProductDto(1L, "Умная лампа", null,
                new BigDecimal("199.90"), false);
        when(productClient.getProductById(1L)).thenReturn(inactive);

        assertThrows(OrderProcessingException.class,
                () -> orchestrationService.createOrder(request(new OrderItemRequest(1L, 1))));

        verify(inventoryClient, never()).reserveStock(any());
        verify(orderService, never()).saveOrder(any());
    }

    @Test
    void createOrder_reserveConflict_rejectsAndDoesNotSave() {
        FeignException conflict = feignException(409);
        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(inventoryClient.reserveStock(any())).thenThrow(conflict);

        assertThrows(OrderProcessingException.class,
                () -> orchestrationService.createOrder(request(new OrderItemRequest(1L, 5))));

        verify(orderService, never()).saveOrder(any());
        verify(inventoryClient, never()).releaseStock(any());
    }

    @Test
    void createOrder_failureAfterSuccessfulReserve_releasesCreatedReserve() {
        ProductDto secondProduct = new ProductDto(2L, "Датчик движения", null,
                new BigDecimal("49.90"), true);
        CreateOrderRequest request = request(
                new OrderItemRequest(1L, 2),
                new OrderItemRequest(2L, 1));
        when(productClient.getProductById(1L)).thenReturn(activeProduct);
        when(productClient.getProductById(2L)).thenReturn(secondProduct);
        when(inventoryClient.reserveStock(new ReserveRequest(1L, 2)))
                .thenReturn(okReserve());
        FeignException conflict = feignException(409);
        when(inventoryClient.reserveStock(new ReserveRequest(2L, 1)))
                .thenThrow(conflict);

        assertThrows(OrderProcessingException.class,
                () -> orchestrationService.createOrder(request));

        // компенсация: резерв первой позиции снят, заказ не сохранён
        verify(inventoryClient).releaseStock(new ReserveRequest(1L, 2));
        verify(orderService, never()).saveOrder(any());
    }

    @Test
    void createOrder_productNotFound_translatedToOrderProcessingException() {
        FeignException notFound = feignException(404);
        when(productClient.getProductById(999L)).thenThrow(notFound);

        OrderProcessingException e = assertThrows(OrderProcessingException.class,
                () -> orchestrationService.createOrder(request(new OrderItemRequest(999L, 1))));

        assertEquals("Товар с id=999 не найден", e.getMessage());
        verify(inventoryClient, never()).reserveStock(any());
    }

    private CreateOrderRequest request(OrderItemRequest... items) {
        return new CreateOrderRequest("Иван Петров", "ivan@example.com", List.of(items));
    }

    private ReserveResponse okReserve() {
        return new ReserveResponse(true, 10, "Товар зарезервирован");
    }

    private static FeignException feignException(int status) {
        FeignException e = org.mockito.Mockito.mock(FeignException.class);
        when(e.status()).thenReturn(status);
        return e;
    }
}
