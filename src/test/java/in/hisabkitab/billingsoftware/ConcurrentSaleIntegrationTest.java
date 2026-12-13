package in.hisabkitab.billingsoftware;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.InsufficientStockException;
import in.hisabkitab.billingsoftware.io.OrderRequest;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.InventoryLotRepository;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import in.hisabkitab.billingsoftware.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:store-workflow;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "gemini.api.key="
})
@ActiveProfiles("dev")
class ConcurrentSaleIntegrationTest {
    @Autowired private OrderService orderService;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private ItemRepository itemRepository;
    @Autowired private InventoryLotRepository lotRepository;
    @Autowired private StoreSettingsRepository storeSettingsRepository;

    @Test
    void twoSimultaneousSalesCannotSellTheSameLastUnit() throws Exception {
        storeSettingsRepository.findByStoreId(StoreContext.DEFAULT_STORE_ID).orElseGet(() ->
                storeSettingsRepository.save(StoreSettingsEntity.builder().storeId(StoreContext.DEFAULT_STORE_ID)
                        .storeCode("CONCURRENT-TEST").shopName("Concurrency Test Store").build()));
        CategoryEntity category = categoryRepository.save(CategoryEntity.builder()
                .categoryId("concurrency-category-" + UUID.randomUUID()).name("Concurrency")
                .bgColor("#000000").imgUrl("").build());
        String itemId = "concurrency-item-" + UUID.randomUUID();
        ItemEntity item = itemRepository.save(ItemEntity.builder().itemId(itemId).name("Last Item")
                .sku("CONC-" + UUID.randomUUID()).price(new BigDecimal("10.00")).stockQuantity(1)
                .lowStockThreshold(0).gstRate(0.0).category(category).imgUrl("").build());
        lotRepository.save(InventoryLotEntity.builder().storeId(StoreContext.DEFAULT_STORE_ID).itemId(itemId)
                .batchNumber("LAST-LOT").expiryDate(LocalDate.now().plusDays(10)).quantity(1).build());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger completed = new AtomicInteger();
        AtomicInteger rejectedForStock = new AtomicInteger();
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit((java.util.concurrent.Callable<Void>) () -> {
                attemptSale(itemId, "9000000011", ready, start, completed, rejectedForStock);
                return null;
            });
            var second = pool.submit((java.util.concurrent.Callable<Void>) () -> {
                attemptSale(itemId, "9000000012", ready, start, completed, rejectedForStock);
                return null;
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both sale workers should reach the start gate");
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, completed.get());
        assertEquals(1, rejectedForStock.get());
        assertEquals(0, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());
        assertEquals(0, lotRepository.findByStoreIdAndItemIdOrderByExpiryDateAsc(
                StoreContext.DEFAULT_STORE_ID, itemId).get(0).getQuantity());
    }

    private void attemptSale(String itemId, String phone, CountDownLatch ready, CountDownLatch start,
                             AtomicInteger completed, AtomicInteger rejectedForStock) throws Exception {
        StoreContext.setStoreId(StoreContext.DEFAULT_STORE_ID);
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Sale start timed out");
            orderService.createOrder(OrderRequest.builder().customerName("Concurrent Customer")
                    .phoneNumber(phone).paymentMethod("CASH")
                    .cartItems(List.of(OrderRequest.OrderItemRequest.builder()
                            .itemId(itemId).name("Last Item").quantity(1).build())).build());
            completed.incrementAndGet();
        } catch (InsufficientStockException expected) {
            rejectedForStock.incrementAndGet();
        } finally {
            StoreContext.clear();
        }
    }
}
