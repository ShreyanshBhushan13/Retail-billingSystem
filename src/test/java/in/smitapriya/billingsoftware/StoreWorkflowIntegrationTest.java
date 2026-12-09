package in.smitapriya.billingsoftware;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.smitapriya.billingsoftware.entity.CategoryEntity;
import in.smitapriya.billingsoftware.entity.ItemEntity;
import in.smitapriya.billingsoftware.repository.CategoryRepository;
import in.smitapriya.billingsoftware.repository.ItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

        String adminToken = login("admin@store.com", "admin123");
        String cashierToken = login("cashier@store.com", "cashier123");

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

        String refundJson = objectMapper.writeValueAsString(Map.of("reason", "Workflow test return"));
        MvcResult refundResult = mockMvc.perform(post("/orders/{orderId}/refund", orderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refundJson))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode refund = objectMapper.readTree(refundResult.getResponse().getContentAsString());
        assertEquals("REFUNDED", refund.path("paymentDetails").path("status").asText());
        assertEquals(4, itemRepository.findByItemId(itemId).orElseThrow().getStockQuantity());
        assertNoAlertForRole(adminToken, itemId);
        assertNoAlertForRole(cashierToken, itemId);
        assertVisibleToRole(adminToken, orderId, "REFUNDED");
        assertVisibleToRole(cashierToken, orderId, "REFUNDED");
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
