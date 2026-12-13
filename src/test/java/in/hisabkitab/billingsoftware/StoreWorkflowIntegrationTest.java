package in.hisabkitab.billingsoftware;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.security.crypto.password.PasswordEncoder;
import in.hisabkitab.billingsoftware.service.InventoryLotService;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:store-workflow;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "gemini.api.key="
})
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Transactional
class StoreWorkflowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private ItemRepository itemRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private StoreSettingsRepository storeSettingsRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private InventoryLotService inventoryLotService;

    @Test
    void cashierSaleAdminStockReceiptLowStockAlertAndRefundAreVisibleToBothRoles() throws Exception {
        CategoryEntity category = categoryRepository.findAll().stream().findFirst()
                .orElseGet(() -> categoryRepository.save(CategoryEntity.builder()
                        .categoryId(UUID.randomUUID().toString())
                        .name("Workflow Test")
                        .bgColor("#198754")
                        .imgUrl("")
                        .build()));
        String itemId = "workflow-" + UUID.randomUUID();
        ItemEntity item = itemRepository.save(ItemEntity.builder()
                .itemId(itemId)
                .name("Workflow Test Item")
                .sku("WF-" + UUID.randomUUID())
                .price(new BigDecimal("10.00"))
                .stockQuantity(2)
                .lowStockThreshold(1)
                .gstRate(0.0)
                .category(category)
                .imgUrl("")
                .build());

        String adminToken = signUpAndLoginAdmin("workflow-admin@store.com", "AdminPass123");
        String cashierToken = createCashierAndLogin(adminToken, "workflow-cashier@store.com", "CashierPass123");

        String saleJson = objectMapper.writeValueAsString(Map.of(
                "customerName", "Workflow Customer",
                "phoneNumber", "9000000000",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of("itemId", itemId, "name", item.getName(), "quantity", 1))
        ));
        MvcResult saleResult = mockMvc.perform(post("/orders")
                        .header("Authorization", "Bearer " + cashierToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(saleJson))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode sale = objectMapper.readTree(saleResult.getResponse().getContentAsString());
        String orderId = sale.path("orderId").asText();
        assertFalse(orderId.isBlank());
        assertEquals(1, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());

        assertAlertForRole(adminToken, "LOW_STOCK", itemId);
        assertAlertForRole(cashierToken, "LOW_STOCK", itemId);
        assertVisibleToRole(adminToken, orderId, "COMPLETED");
        assertVisibleToRole(cashierToken, orderId, "COMPLETED");

        String receiptJson = objectMapper.writeValueAsString(Map.of(
                "supplierName", "Workflow Supplier",
                "invoiceNumber", "WF-INV-1",
                "lines", List.of(Map.of("itemId", itemId, "quantity", 2, "unitCost", 5.00))
        ));
        mockMvc.perform(post("/ai/admin/invoice-receive")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(receiptJson))
                .andExpect(status().isOk());
        assertEquals(3, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());

        // Both Admin and Cashier see recent stock updates; only Admin can access cashier sign-in logs
        assertTrue(containsAlert(getJson(adminToken, "/ai/anomalies").path("stockUpdates"), "STOCK_UPDATED", itemId));
        assertTrue(containsAlert(getJson(cashierToken, "/ai/anomalies").path("stockUpdates"), "STOCK_UPDATED", itemId));
        mockMvc.perform(get("/admin/cashier-logins").header("Authorization", "Bearer " + cashierToken))
                .andExpect(status().isForbidden());
        assertFalse(getJson(adminToken, "/admin/cashier-logins").isEmpty());

        JsonNode reportBeforeRefund = getJson(adminToken, "/admin/inventory/reports?days=365");
        assertTrue(containsProduct(reportBeforeRefund.path("fastMoving"), itemId));

        String refundJson = objectMapper.writeValueAsString(Map.of("reason", "Workflow test return"));
        MvcResult refundResult = mockMvc.perform(post("/orders/{orderId}/refund", orderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundJson))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode refund = objectMapper.readTree(refundResult.getResponse().getContentAsString());
        assertEquals("REFUNDED", refund.path("paymentDetails").path("status").asText());
        assertEquals("Workflow test return", refund.path("paymentDetails").path("refundReason").asText());
        assertFalse(refund.path("paymentDetails").path("refundedAt").asText().isBlank());
        assertEquals(4, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());
        assertNoAlertForRole(adminToken, itemId);
        assertNoAlertForRole(cashierToken, itemId);
        assertVisibleToRole(adminToken, orderId, "REFUNDED");
        assertVisibleToRole(cashierToken, orderId, "REFUNDED");

        JsonNode movements = getJson(adminToken, "/admin/stock-movements?itemId=" + itemId + "&limit=50");
        assertTrue(containsMovement(movements, "SALE"));
        assertTrue(containsMovement(movements, "SUPPLIER_RECEIPT"));
        assertTrue(containsMovement(movements, "SALE_REVERSAL"));
    }

    @Test
    void categoryArchivePurchaseOrderReceiptAndDeadStockReportUseDatabaseRecords() throws Exception {
        CategoryEntity category = categoryRepository.save(CategoryEntity.builder()
                .categoryId(UUID.randomUUID().toString()).name("Inventory Feature Test")
                .bgColor("#198754").imgUrl("").build());
        String itemId = "feature-" + UUID.randomUUID();
        ItemEntity item = itemRepository.save(ItemEntity.builder().itemId(itemId).name("Feature Test Product")
                .sku("FT-" + UUID.randomUUID()).price(new BigDecimal("10.00"))
                .purchaseCost(new BigDecimal("4.00")).stockQuantity(3).lowStockThreshold(1)
                .gstRate(0.0).category(category).imgUrl("").build());
        String adminToken = signUpAndLoginAdmin("feature-admin@store.com", "AdminPass123");

        String draftRequest = objectMapper.writeValueAsString(Map.of("supplierName", "Feature Supplier",
                "lines", List.of(Map.of("itemId", itemId, "quantity", 5))));
        MvcResult draftResult = mockMvc.perform(post("/admin/purchase-orders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(draftRequest))
                .andExpect(status().isCreated()).andReturn();
        JsonNode draft = objectMapper.readTree(draftResult.getResponse().getContentAsString());
        assertEquals("DRAFT", draft.path("status").asText());
        String orderNumber = draft.path("orderNumber").asText();
        mockMvc.perform(post("/admin/purchase-orders/{orderNumber}/receive", orderNumber)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        assertEquals(8, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());

        mockMvc.perform(delete("/admin/categories/{categoryId}", category.getCategoryId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertTrue(itemRepository.findByItemId(itemId).orElseThrow().getArchived());
        mockMvc.perform(post("/admin/categories/{categoryId}/restore", category.getCategoryId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertFalse(itemRepository.findByItemId(itemId).orElseThrow().getArchived());

        mockMvc.perform(delete("/admin/items/{itemId}", itemId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertTrue(itemRepository.findByItemId(itemId).orElseThrow().getArchived());
        mockMvc.perform(post("/admin/items/{itemId}/restore", itemId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertFalse(itemRepository.findByItemId(itemId).orElseThrow().getArchived());

        MvcResult cancelDraftResult = mockMvc.perform(post("/admin/purchase-orders")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(draftRequest))
                .andExpect(status().isCreated()).andReturn();
        String cancelOrderNumber = objectMapper.readTree(cancelDraftResult.getResponse().getContentAsString())
                .path("orderNumber").asText();
        MvcResult cancelledResult = mockMvc.perform(post("/admin/purchase-orders/{orderNumber}/cancel", cancelOrderNumber)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        assertEquals("CANCELLED", objectMapper.readTree(cancelledResult.getResponse().getContentAsString()).path("status").asText());

        JsonNode report = getJson(adminToken, "/admin/inventory/reports?days=365");
        assertTrue(containsProduct(report.path("deadStock"), itemId));
        JsonNode movements = getJson(adminToken, "/admin/stock-movements?itemId=" + itemId + "&limit=50");
        assertTrue(containsMovement(movements, "PURCHASE_ORDER_RECEIPT"));
        assertTrue(containsMovement(movements, "ARCHIVE"));
        assertTrue(containsMovement(movements, "RESTORE"));
    }

    @Test
    void lotsAreReceivedDeductedFefoAndRestoredToTheirOriginalBatchesOnRefund() throws Exception {
        String adminToken = signUpAndLoginAdmin("lot-admin@store.com", "AdminPass123");
        CategoryEntity category = categoryRepository.findAll().stream().findFirst().orElseGet(() ->
                categoryRepository.save(CategoryEntity.builder().categoryId(UUID.randomUUID().toString())
                        .name("Lot Test").bgColor("#198754").imgUrl("").build()));
        String itemId = "lot-item-" + UUID.randomUUID();
        ItemEntity item = itemRepository.save(ItemEntity.builder().itemId(itemId).name("Lot Test Medicine")
                .sku("LOT-" + UUID.randomUUID()).price(new BigDecimal("10.00")).stockQuantity(0)
                .lowStockThreshold(0).gstRate(0.0).category(category).imgUrl("").build());

        item.setStockQuantity(3);
        itemRepository.save(item);
        inventoryLotService.receive(item, "BATCH-LATE", java.time.LocalDate.now().plusDays(30), 3,
                new BigDecimal("4.00"), "RECEIVE-LATE", "SUPPLIER_RECEIPT");
        item.setStockQuantity(5);
        itemRepository.save(item);
        inventoryLotService.receive(item, "BATCH-EARLY", java.time.LocalDate.now().plusDays(3), 2,
                new BigDecimal("4.50"), "RECEIVE-EARLY", "SUPPLIER_RECEIPT");

        String cashierToken = createCashierAndLogin(adminToken, "lot-cashier@store.com", "CashierPass123");
        String saleJson = objectMapper.writeValueAsString(Map.of("customerName", "Lot Buyer",
                "phoneNumber", "9000000010", "paymentMethod", "CASH",
                "cartItems", List.of(Map.of("itemId", itemId, "name", item.getName(), "quantity", 3))));
        JsonNode sale = objectMapper.readTree(mockMvc.perform(post("/orders")
                        .header("Authorization", "Bearer " + cashierToken)
                        .contentType(MediaType.APPLICATION_JSON).content(saleJson))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        JsonNode afterSale = getJson(adminToken, "/admin/items/" + itemId + "/lots");
        assertEquals(0, findLot(afterSale, "BATCH-EARLY").path("quantity").asInt());
        assertEquals(2, findLot(afterSale, "BATCH-LATE").path("quantity").asInt());
        String orderId = sale.path("orderId").asText();
        mockMvc.perform(post("/orders/{orderId}/refund", orderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Lot test return\"}"))
                .andExpect(status().isOk());

        JsonNode afterRefund = getJson(adminToken, "/admin/items/" + itemId + "/lots");
        assertEquals(2, findLot(afterRefund, "BATCH-EARLY").path("quantity").asInt());
        assertEquals(3, findLot(afterRefund, "BATCH-LATE").path("quantity").asInt());
    }

    private JsonNode findLot(JsonNode lots, String batchNumber) {
        for (JsonNode lot : lots) if (batchNumber.equals(lot.path("batchNumber").asText())) return lot;
        fail("Missing inventory lot " + batchNumber + " in " + lots);
        return objectMapper.createObjectNode();
    }

    private String signUpAndLoginAdmin(String email, String password) throws Exception {
        String storeId = "store-default";
        storeSettingsRepository.findByStoreId(storeId).orElseGet(() -> storeSettingsRepository.save(
                StoreSettingsEntity.builder().storeId(storeId).storeCode("DEFAULT-TEST")
                        .shopName("Workflow Test Store").shopType("GENERAL").build()));
        userRepository.save(UserEntity.builder().userId(UUID.randomUUID().toString()).storeId(storeId)
                .name("Workflow Admin").email(email).password(passwordEncoder.encode(password))
                .role("ROLE_ADMIN").accessApproved(true).initialAdmin(true).authVersion(0).build());
        return login(email, password);
    }

    private String createCashierAndLogin(String adminToken, String email, String password) throws Exception {
        userRepository.save(UserEntity.builder().userId(UUID.randomUUID().toString()).storeId("store-default")
                .name("Workflow Cashier").email(email).password(passwordEncoder.encode(password))
                .role("ROLE_USER").accessApproved(true).initialAdmin(false).authVersion(0).build());
        return login(email, password);
    }

    private String login(String email, String password) throws Exception {
        String body = objectMapper.writeValueAsString(Map.of("email", email, "password", password));
        MvcResult result = mockMvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("token").asText();
    }

    private void assertAlertForRole(String token, String type, String itemId) throws Exception {
        JsonNode alerts = getJson(token, "/ai/anomalies").path("alerts");
        assertTrue(containsAlert(alerts, type, itemId), "Expected " + type + " for " + itemId);
    }

    private void assertNoAlertForRole(String token, String itemId) throws Exception {
        JsonNode alerts = getJson(token, "/ai/anomalies").path("alerts");
        assertFalse(containsAnyAlertForItem(alerts, itemId), "Expected resolved stock alert for " + itemId);
    }

    private boolean containsAlert(JsonNode alerts, String type, String itemId) {
        for (JsonNode alert : alerts) {
            if (type.equals(alert.path("type").asText()) && itemId.equals(alert.path("itemId").asText())) return true;
        }
        return false;
    }

    private boolean containsAnyAlertForItem(JsonNode alerts, String itemId) {
        for (JsonNode alert : alerts) {
            if (itemId.equals(alert.path("itemId").asText())) return true;
        }
        return false;
    }

    private boolean containsProduct(JsonNode products, String itemId) {
        for (JsonNode product : products) if (itemId.equals(product.path("itemId").asText())) return true;
        return false;
    }

    private boolean containsMovement(JsonNode movements, String type) {
        for (JsonNode movement : movements) if (type.equals(movement.path("movementType").asText())) return true;
        return false;
    }

    private void assertVisibleToRole(String token, String orderId, String expectedStatus) throws Exception {
        JsonNode orders = getJson(token, "/orders/latest?pageNo=0&pageSize=100").path("content");
        boolean found = false;
        for (JsonNode order : orders) {
            if (orderId.equals(order.path("orderId").asText())) {
                assertEquals(expectedStatus, order.path("paymentDetails").path("status").asText());
                found = true;
            }
        }
        assertTrue(found, "Expected order " + orderId + " in role view");
        assertTrue(getJson(token, "/dashboard").isObject());
        assertTrue(getJson(token, "/items").isArray());
    }

    private JsonNode getJson(String token, String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
