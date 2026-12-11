package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ForecastServiceTest {

    private static final String ITEM_ID = "forecast-item";

    @Test
    void hidesMeasuredScoresWhenSalesHistoryIsInsufficient() {
        ForecastService service = serviceWithOrders(List.of(orderOn(LocalDate.now(), 10)));

        Map<String, Object> result = service.generateDemandForecastAndMarketInsights(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) ((List<?>) result.get("itemForecasts")).get(0);

        assertNull(result.get("forecastAccuracyPercent"));
        assertNull(item.get("backtestedAccuracyPercent"));
        assertEquals(10, item.get("accuracySampleUnits"));
    }

    @Test
    void reportsPerItemHoldoutScoreOnlyAfterThatItemHasEnoughHistory() {
        LocalDate today = LocalDate.now();
        List<OrderEntity> orders = List.of(
                orderOn(today.minusDays(80), 1),
                orderOn(today.minusDays(70), 1),
                orderOn(today.minusDays(60), 1),
                orderOn(today.minusDays(50), 1),
                orderOn(today.minusDays(40), 1),
                orderOn(today.minusDays(30), 1),
                orderOn(today.minusDays(20), 2),
                orderOn(today.minusDays(15), 2),
                orderOn(today.minusDays(10), 2),
                orderOn(today.minusDays(5), 2),
                orderOn(today.minusDays(1), 2)
        );
        ForecastService service = serviceWithOrders(orders);

        Map<String, Object> result = service.generateDemandForecastAndMarketInsights(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> item = (Map<String, Object>) ((List<?>) result.get("itemForecasts")).get(0);

        assertNull(result.get("forecastAccuracyPercent"), "Store-wide score needs more evaluated units");
        assertNotNull(item.get("backtestedAccuracyPercent"));
        assertEquals(10, item.get("accuracySampleUnits"));
        assertEquals(5, item.get("accuracySampleSalesDays"));
    }

    private ForecastService serviceWithOrders(List<OrderEntity> orders) {
        OrderEntityRepository orderRepository = mock(OrderEntityRepository.class);
        ItemRepository itemRepository = mock(ItemRepository.class);
        GeminiService geminiService = mock(GeminiService.class);
        when(orderRepository.findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(eq(StoreContext.DEFAULT_STORE_ID), any())).thenReturn(orders);
        when(itemRepository.findActiveItemsByStoreId(StoreContext.DEFAULT_STORE_ID)).thenReturn(List.of(ItemEntity.builder()
                .itemId(ITEM_ID)
                .name("Forecast Test Item")
                .sku("FC-TEST")
                .price(new BigDecimal("12.00"))
                .stockQuantity(20)
                .lowStockThreshold(5)
                .build()));
        when(geminiService.generateJson(anyString())).thenThrow(new RuntimeException("AI unavailable"));
        return new ForecastService(orderRepository, itemRepository, geminiService);
    }

    private OrderEntity orderOn(LocalDate date, int quantity) {
        return OrderEntity.builder()
                .orderId("order-" + date)
                .createdAt(date.atTime(12, 0))
                .paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.COMPLETED).build())
                .items(List.of(OrderItemEntity.builder()
                        .itemId(ITEM_ID)
                        .name("Forecast Test Item")
                        .price(12.0)
                        .quantity(quantity)
                        .build()))
                .build();
    }
}
