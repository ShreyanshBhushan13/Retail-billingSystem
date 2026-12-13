package in.hisabkitab.billingsoftware;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:multi-store-isolation;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class MultiStoreIsolationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired private StoreSettingsRepository storeSettingsRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CategoryRepository categoryRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void storesMaintainIsolatedUsersSettingsCatalogSkusOrdersAndDashboards() throws Exception {
        // Seed Google-registered stores directly; password signup is intentionally retired.
        JsonNode regA = createStore("store-greenleaf", "GREENLEAF-TEST", "Green Leaf Pharmacy",
                "PHARMACY", "asha@greenleaf.test", "Asha Pharma Admin", "care@greenleaf.test",
                "9876543210", "14 MG Road, Bengaluru", "greenleaf@upi", "Get well soon!");
        JsonNode regB = createStore("store-bytetech", "BYTETECH-TEST", "ByteTech Electronics",
                "ELECTRONICS", "rohan@bytetech.test", "Rohan Tech Admin", "support@bytetech.test",
                "9123456780", "22 Indiranagar, Bengaluru", "bytetech@upi", "1 Year Store Warranty");

        String storeAId = regA.path("storeId").asText();
        String storeBId = regB.path("storeId").asText();
        String storeACode = regA.path("storeCode").asText();
        String storeBCode = regB.path("storeCode").asText();

        assertFalse(storeAId.isBlank());
        assertFalse(storeBId.isBlank());
        assertNotEquals(storeAId, storeBId);
        assertNotEquals(storeACode, storeBCode);
        assertEquals("PHARMACY", regA.path("shopType").asText());
        assertEquals("ELECTRONICS", regB.path("shopType").asText());

        // 2. Login as Store A Admin & Store B Admin
        JsonNode loginA = postJson("/login", Map.of(
                "email", "asha@greenleaf.test",
                "password", "Password123"
        ), 200);
        JsonNode loginB = postJson("/login", Map.of(
                "email", "rohan@bytetech.test",
                "password", "Password123"
        ), 200);

        String tokenA = loginA.path("token").asText();
        String tokenB = loginB.path("token").asText();
        assertEquals("Green Leaf Pharmacy", loginA.path("shopName").asText());
        assertEquals("ByteTech Electronics", loginB.path("shopName").asText());

        // 3. Settings & Starter Categories are isolated per store
        JsonNode settingsA = getJson("/settings", tokenA);
        JsonNode settingsB = getJson("/settings", tokenB);
        assertEquals("Green Leaf Pharmacy", settingsA.path("shopName").asText());
        assertEquals("greenleaf@upi", settingsA.path("upiVpa").asText());
        assertEquals("Get well soon!", settingsA.path("receiptFooter").asText());
        assertEquals("ByteTech Electronics", settingsB.path("shopName").asText());
        assertEquals("bytetech@upi", settingsB.path("upiVpa").asText());

        JsonNode catsA = getJson("/categories", tokenA);
        JsonNode catsB = getJson("/categories", tokenB);
        assertTrue(catsA.size() >= 1);
        assertTrue(catsB.size() >= 1);
        String catAId = catsA.get(0).path("categoryId").asText();
        String catBId = catsB.get(0).path("categoryId").asText();

        // 4. Staff signup via Store Code B joins only Store B and cannot be modified by Store A Admin
        UserEntity meera = saveUser(storeBId, "meera@bytetech.test", "Meera Cashier", "ROLE_USER", true);
        String meeraUserId = meera.getUserId();

        JsonNode usersA = getJson("/admin/users", tokenA);
        JsonNode usersB = getJson("/admin/users", tokenB);
        assertEquals(1, usersA.size());
        assertEquals(2, usersB.size());

        // Store A Admin cannot approve or delete Store B's cashier
        mockMvc.perform(patch("/admin/users/{id}/access", meeraUserId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isNotFound());

        // Store B Admin approves Store B's cashier
        mockMvc.perform(patch("/admin/users/{id}/access", meeraUserId)
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessApproved").value(true));

        String meeraToken = postJson("/login", Map.of(
                "email", "meera@bytetech.test",
                "password", "Password123"
        ), 200).path("token").asText();

        // 5. Same SKU "SHARED-001" allowed cleanly in both Store A and Store B without collision
        JsonNode itemA = addItem(tokenA, Map.of(
                "name", "Vitamin C Strip",
                "description", "Immunity pack",
                "price", 150,
                "categoryId", catAId,
                "stockQuantity", 25,
                "lowStockThreshold", 5,
                "sku", "SHARED-001",
                "gstRate", 12
        ));
        JsonNode itemB = addItem(tokenB, Map.of(
                "name", "USB-C Fast Cable",
                "description", "Braided cable",
                "price", 999,
                "categoryId", catBId,
                "stockQuantity", 15,
                "lowStockThreshold", 3,
                "sku", "SHARED-001",
                "gstRate", 18
        ));

        String itemAId = itemA.path("itemId").asText();
        String itemBId = itemB.path("itemId").asText();

        assertEquals("Vitamin C Strip", getJson("/items/sku/SHARED-001", tokenA).path("name").asText());
        assertEquals("USB-C Fast Cable", getJson("/items/sku/SHARED-001", meeraToken).path("name").asText());

        JsonNode itemsA = getJson("/items", tokenA);
        JsonNode itemsB = getJson("/items", meeraToken);
        assertEquals(1, itemsA.size());
        assertEquals(1, itemsB.size());

        // 6. Store A cannot place an order using Store B's itemId
        mockMvc.perform(post("/orders")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "customerName", "Walk In",
                                "phoneNumber", "9876543211",
                                "paymentMethod", "CASH",
                                "cartItems", List.of(Map.of(
                                        "itemId", itemBId,
                                        "name", "USB-C Fast Cable",
                                        "price", 999,
                                        "quantity", 1
                                ))
                        ))))
                .andExpect(status().isNotFound());

        // 7. Store A order updates only Store A dashboard & cannot be accessed/deleted by Store B
        JsonNode orderA = postJson("/orders", tokenA, Map.of(
                "customerName", "Kiran",
                "phoneNumber", "9876543211",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", itemAId,
                        "name", "Vitamin C Strip",
                        "price", 150,
                        "quantity", 2
                ))
        ), 201);
        String orderAId = orderA.path("orderId").asText();

        JsonNode dashA = getJson("/dashboard", tokenA);
        JsonNode dashB = getJson("/dashboard", tokenB);
        assertEquals(1L, dashA.path("todayOrderCount").asLong());
        assertTrue(dashA.path("todaySales").asDouble() > 0.0);
        assertEquals(0L, dashB.path("todayOrderCount").asLong());
        assertEquals(0.0, dashB.path("todaySales").asDouble());

        mockMvc.perform(delete("/orders/{orderId}", orderAId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // 8. Minimal signup (only name, email, password) auto-creates a store configurable later in /admin/settings
        JsonNode minimalReg = createStore("store-priya", "PRIYA-TEST", "Priya's Store", "GENERAL",
                "priya@minimalshop.test", "Priya", "priya@minimalshop.test", "9876501234",
                "", "priyabakery@upi", "Thank you!");
        assertEquals("Priya's Store", minimalReg.path("shopName").asText());
        assertEquals("GENERAL", minimalReg.path("shopType").asText());
        assertTrue(minimalReg.path("accessApproved").asBoolean());

        String priyaToken = postJson("/login", Map.of(
                "email", "priya@minimalshop.test",
                "password", "Password123"
        ), 200).path("token").asText();

        MockMultipartFile incompleteSettings = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "shopName", "Priya Fresh Bakery",
                        "upiVpa", "priyabakery@upi"
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(incompleteSettings)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isBadRequest());

        MockMultipartFile updatedSettings = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "shopName", "Priya Fresh Bakery",
                        "shopType", "BAKERY",
                        "email", "orders@priyabakery.test",
                        "phone", "9876501234",
                        "address", "18 Church Street, Bengaluru",
                        "upiVpa", "priyabakery@upi",
                        "receiptFooter", "Baked fresh daily!"
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(updatedSettings)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shopName").value("Priya Fresh Bakery"))
                .andExpect(jsonPath("$.shopType").value("BAKERY"))
                .andExpect(jsonPath("$.phone").value("9876501234"))
                .andExpect(jsonPath("$.email").value("orders@priyabakery.test"))
                .andExpect(jsonPath("$.address").value("18 Church Street, Bengaluru"));

        // Verify Store A was unaffected
        assertEquals("Green Leaf Pharmacy", getJson("/settings", tokenA).path("shopName").asText());

        // 9. AI Business Summary uses active date/filter when provided, else falls back to overall
        String todayIso = java.time.LocalDate.now().toString();
        JsonNode filteredSummaryHit = postJson("/orders/summarize", tokenA, Map.of(
                "language", "English",
                "fromDate", todayIso,
                "toDate", todayIso
        ), 200);
        assertTrue(filteredSummaryHit.path("filtered").asBoolean());
        assertEquals(1, filteredSummaryHit.path("matchedOrderCount").asInt());
        assertEquals(todayIso, filteredSummaryHit.path("periodLabel").asText());

        JsonNode filteredSummaryEmpty = postJson("/orders/summarize", tokenA, Map.of(
                "language", "English",
                "fromDate", "2099-01-01",
                "toDate", "2099-01-01"
        ), 200);
        assertTrue(filteredSummaryEmpty.path("filtered").asBoolean());
        assertEquals(0, filteredSummaryEmpty.path("matchedOrderCount").asInt());
        assertTrue(filteredSummaryEmpty.path("headline").asText().contains("2099-01-01"));

        JsonNode overallSummary = postJson("/orders/summarize", tokenA, Map.of(
                "language", "English"
        ), 200);
        assertFalse(overallSummary.path("filtered").asBoolean());
        assertEquals("Overall Store Summary", overallSummary.path("periodLabel").asText());

        // 10. Pending/revoked login returns 403 disabled message, and initial admin cannot lock out themselves
        UserEntity pending = saveUser(storeBId, "pending@bytetech.test", "Pending Staff", "ROLE_USER", false);
        JsonNode unapprovedB = objectMapper.valueToTree(Map.of("userId", pending.getUserId(),
                "storeId", pending.getStoreId(), "accessApproved", pending.getAccessApproved()));
        assertFalse(unapprovedB.path("accessApproved").asBoolean());

        mockMvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "pending@bytetech.test",
                                "password", "Password123"
                        ))))
                .andExpect(status().isForbidden());

        String ashaAdminId = regA.path("userId").asText();
        mockMvc.perform(patch("/admin/users/{id}/access", ashaAdminId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":false}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/admin/users/{id}/role", ashaAdminId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROLE_USER\"}"))
                .andExpect(status().isBadRequest());

        // 11. Cashier sign-in notification feed is populated on cashier login and isolated by store
        JsonNode storeACashierLogins = getJson("/admin/cashier-logins", tokenA);
        JsonNode storeBCashierLogins = getJson("/admin/cashier-logins", tokenB);
        assertEquals(0, storeACashierLogins.size());
        assertEquals(1, storeBCashierLogins.size());
        assertEquals("meera@bytetech.test", storeBCashierLogins.get(0).path("actorEmail").asText());

        // 12. Store Admin can reset own store cashier password (cross-store and admin targets rejected)
        mockMvc.perform(patch("/admin/users/{id}/password", meeraUserId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"TempPass@2026\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/admin/users/{id}/password", ashaAdminId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"TempPass@2026\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/admin/users/{id}/password", meeraUserId)
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"TempPass@2026\"}"))
                .andExpect(status().isOk());

        postJson("/login", Map.of("email", "meera@bytetech.test", "password", "Password123"), 401);
        String meeraTempToken = postJson("/login", Map.of(
                "email", "meera@bytetech.test",
                "password", "TempPass@2026"
        ), 200).path("token").asText();

        // 13. Logged-in user can change their own password cleanly
        mockMvc.perform(put("/account/password")
                        .header("Authorization", "Bearer " + meeraTempToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPass\",\"newPassword\":\"MeeraNew@2026\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/account/password")
                        .header("Authorization", "Bearer " + meeraTempToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"TempPass@2026\",\"newPassword\":\"MeeraNew@2026\"}"))
                .andExpect(status().isNoContent());

        meeraToken = postJson("/login", Map.of(
                "email", "meera@bytetech.test",
                "password", "MeeraNew@2026"
        ), 200).path("token").asText();

        // 14. Store Recovery Code resets Store Admin password, rotates single-use code, and rejects cashiers
        String initialRecoveryCodeA = regA.path("recoveryCode").asText();
        assertFalse(initialRecoveryCodeA.isBlank());
        assertTrue(settingsA.path("recoveryCodeConfigured").asBoolean());

        postJson("/auth/recovery-reset", Map.of(
                "email", "meera@bytetech.test",
                "recoveryCode", initialRecoveryCodeA,
                "newPassword", "BlockedCashier@2026"
        ), 400);

        JsonNode recoveryResetA = postJson("/auth/recovery-reset", Map.of(
                "email", "asha@greenleaf.test",
                "recoveryCode", initialRecoveryCodeA,
                "newPassword", "AshaReset@2026"
        ), 200);
        String rotatedRecoveryCodeA = recoveryResetA.path("recoveryCode").asText();
        assertFalse(rotatedRecoveryCodeA.isBlank());
        assertNotEquals(initialRecoveryCodeA, rotatedRecoveryCodeA);

        postJson("/auth/recovery-reset", Map.of(
                "email", "asha@greenleaf.test",
                "recoveryCode", initialRecoveryCodeA,
                "newPassword", "ReuseFail@2026"
        ), 400);

        postJson("/login", Map.of("email", "asha@greenleaf.test", "password", "Password123"), 401);
        String tokenAReset = postJson("/login", Map.of(
                "email", "asha@greenleaf.test",
                "password", "AshaReset@2026"
        ), 200).path("token").asText();
        tokenA = tokenAReset; // Password reset invalidates the token issued before the reset.

        JsonNode regenCodeResp = postJson("/admin/settings/recovery-code", tokenAReset, Map.of(), 200);
        String latestCodeA = regenCodeResp.path("recoveryCode").asText();
        assertFalse(latestCodeA.isBlank());
        assertNotEquals(rotatedRecoveryCodeA, latestCodeA);

        // 15. CORS preflight allows local Vite fallback ports (e.g., 127.0.0.1:5174 and localhost:5173)
        mockMvc.perform(options("/login")
                        .header("Origin", "http://127.0.0.1:5174")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5174"));

        // 16. Per-store Loyalty Points configuration (toggle, %, point value, min order)
        MockMultipartFile loyaltyStoreASettings = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.ofEntries(
                        Map.entry("shopName", "Green Leaf Pharmacy"),
                        Map.entry("email", "care@greenleaf.test"),
                        Map.entry("phone", "9876543210"),
                        Map.entry("address", "14 MG Road, Bengaluru"),
                        Map.entry("upiVpa", "greenleaf@upi"),
                        Map.entry("loyaltyEnabled", true),
                        Map.entry("loyaltyEarnPercent", 5.0),
                        Map.entry("loyaltyPointValue", 2.0),
                        Map.entry("loyaltyMinOrderAmount", 500.0)
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(loyaltyStoreASettings)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + tokenAReset))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loyaltyEnabled").value(true))
                .andExpect(jsonPath("$.loyaltyEarnPercent").value(5.0))
                .andExpect(jsonPath("$.loyaltyPointValue").value(2.0))
                .andExpect(jsonPath("$.loyaltyMinOrderAmount").value(500.0));

        // Bill below minOrderAmount (₹500) earns 0 points
        JsonNode smallOrder = postJson("/orders", tokenAReset, Map.of(
                "customerName", "Maya",
                "phoneNumber", "9811112222",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", itemAId,
                        "name", "Vitamin C Strip",
                        "price", 150,
                        "quantity", 1
                ))
        ), 201);
        assertEquals(0, smallOrder.path("loyaltyPointsEarned").asInt());

        // Bill >= ₹500 (subtotal 150*4 = 600 + 12% GST = 672 -> 5% = ₹33.60 -> / ₹2 = 16 pts)
        JsonNode bigOrder = postJson("/orders", tokenAReset, Map.of(
                "customerName", "Maya",
                "phoneNumber", "9811112222",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", itemAId,
                        "name", "Vitamin C Strip",
                        "price", 150,
                        "quantity", 4
                ))
        ), 201);
        assertEquals(16, bigOrder.path("loyaltyPointsEarned").asInt());

        // Redeem 5 pts at ₹2/pt = ₹10 discount
        JsonNode redeemOrder = postJson("/orders", tokenAReset, Map.of(
                "customerName", "Maya",
                "phoneNumber", "9811112222",
                "paymentMethod", "CASH",
                "loyaltyPointsToRedeem", 5,
                "cartItems", List.of(Map.of(
                        "itemId", itemAId,
                        "name", "Vitamin C Strip",
                        "price", 150,
                        "quantity", 1
                ))
        ), 201);
        assertEquals(5, redeemOrder.path("loyaltyPointsRedeemed").asInt());
        assertEquals(10.0, redeemOrder.path("discountAmount").asDouble(), 0.01);

        // Store B disables loyalty -> 0 points earned & redeeming rejected with 400
        MockMultipartFile loyaltyDisabledB = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "shopName", "ByteTech Electronics",
                        "email", "support@bytetech.test",
                        "phone", "9123456780",
                        "address", "22 Indiranagar, Bengaluru",
                        "upiVpa", "bytetech@upi",
                        "loyaltyEnabled", false
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(loyaltyDisabledB)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loyaltyEnabled").value(false));

        JsonNode disabledEarnOrder = postJson("/orders", meeraToken, Map.of(
                "customerName", "Dev",
                "phoneNumber", "9822223333",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", itemBId,
                        "name", "USB-C Fast Cable",
                        "price", 499,
                        "quantity", 2
                ))
        ), 201);
        assertEquals(0, disabledEarnOrder.path("loyaltyPointsEarned").asInt());

        postJson("/orders", meeraToken, Map.of(
                "customerName", "Dev",
                "phoneNumber", "9822223333",
                "paymentMethod", "CASH",
                "loyaltyPointsToRedeem", 1,
                "cartItems", List.of(Map.of(
                        "itemId", itemBId,
                        "name", "USB-C Fast Cable",
                        "price", 499,
                        "quantity", 1
                ))
        ), 400);

        // Quick loyalty patch toggle + expiry date ("when to be issued") works independently like promos
        mockMvc.perform(patch("/admin/settings/loyalty")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"loyaltyEnabled\":true,\"loyaltyEarnPercent\":2.0,\"loyaltyPointValue\":1.0,\"loyaltyMinOrderAmount\":100.0,\"loyaltyValidUntil\":\"2020-01-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loyaltyEnabled").value(true))
                .andExpect(jsonPath("$.loyaltyValidUntil").value("2020-01-01"));

        JsonNode expiredLoyaltyOrder = postJson("/orders", meeraToken, Map.of(
                "customerName", "Dev",
                "phoneNumber", "9822223333",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", itemBId,
                        "name", "USB-C Fast Cable",
                        "price", 499,
                        "quantity", 1
                ))
        ), 201);
        assertEquals(0, expiredLoyaltyOrder.path("loyaltyPointsEarned").asInt());

        // 15. Category update (photo upload later + description + remove photo) & cross-store isolation
        MockMultipartFile updatedCatPart = new MockMultipartFile(
                "category", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "name", "Wellness & OTC",
                        "description", "Everyday vitamins and OTC essentials",
                        "bgColor", "#14532d"
                )).getBytes(StandardCharsets.UTF_8));
        MockMultipartFile catPhoto = new MockMultipartFile(
                "file", "cat.png", "image/png", new byte[]{1, 2, 3, 4});
        mockMvc.perform(multipart("/admin/categories/{categoryId}", catAId)
                        .file(updatedCatPart)
                        .file(catPhoto)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Wellness & OTC"))
                .andExpect(jsonPath("$.description").value("Everyday vitamins and OTC essentials"))
                .andExpect(jsonPath("$.imgUrl").isNotEmpty());

        MockMultipartFile clearCatPhotoPart = new MockMultipartFile(
                "category", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "name", "Wellness & OTC",
                        "description", "Updated description",
                        "bgColor", "#14532d",
                        "imgUrl", ""
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/categories/{categoryId}", catAId)
                        .file(clearCatPhotoPart)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imgUrl").value(""));

        mockMvc.perform(multipart("/admin/categories/{categoryId}", catBId)
                        .file(clearCatPhotoPart)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNotFound());

        // 16. Shop logo upload and removal back to general default image
        MockMultipartFile logoFile = new MockMultipartFile(
                "file", "logo.png", "image/png", new byte[]{5, 6, 7, 8});
        MockMultipartFile settingsWithLogo = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "shopName", "Priya Fresh Bakery",
                        "shopType", "BAKERY",
                        "email", "orders@priyabakery.test",
                        "phone", "9876501234",
                        "address", "18 Church Street, Bengaluru",
                        "upiVpa", "priyabakery@upi"
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(settingsWithLogo)
                        .file(logoFile)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").isNotEmpty());

        MockMultipartFile clearLogoSettings = new MockMultipartFile(
                "settings", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "shopName", "Priya Fresh Bakery",
                        "shopType", "BAKERY",
                        "email", "orders@priyabakery.test",
                        "phone", "9876501234",
                        "address", "18 Church Street, Bengaluru",
                        "upiVpa", "priyabakery@upi",
                        "logoUrl", ""
                )).getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/admin/settings")
                        .file(clearLogoSettings)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .header("Authorization", "Bearer " + priyaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").value(org.hamcrest.Matchers.nullValue()));

        // 17. Permanent delete from Archive (items & categories) with store isolation
        MockMultipartFile tempCatPart = new MockMultipartFile(
                "category", "", "application/json",
                objectMapper.writeValueAsString(Map.of(
                        "name", "Temp Archive Cat",
                        "description", "To be deleted",
                        "bgColor", "#333333"
                )).getBytes(StandardCharsets.UTF_8));
        String tempCatId = objectMapper.readTree(
                mockMvc.perform(multipart("/admin/categories")
                                .file(tempCatPart)
                                .header("Authorization", "Bearer " + tokenA))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString())
                .path("categoryId").asText();

        String tempItemId = addItem(tokenA, Map.of(
                "name", "Temp Archived Item",
                "sku", "TEMP-DEL-001",
                "price", 50,
                "categoryId", tempCatId,
                "stockQuantity", 5,
                "lowStockThreshold", 1,
                "gstRate", 5
        )).path("itemId").asText();

        // Active item/category cannot be permanently deleted before archiving
        mockMvc.perform(delete("/admin/items/{itemId}/permanent", tempItemId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/admin/categories/{categoryId}/permanent", tempCatId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isBadRequest());

        // Archive and permanently delete item, then archive and permanently delete category
        mockMvc.perform(delete("/admin/items/{itemId}", tempItemId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/admin/items/{itemId}/permanent", tempItemId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/admin/items/{itemId}/permanent", tempItemId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/admin/categories/{categoryId}", tempCatId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/admin/categories/{categoryId}/permanent", tempCatId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/admin/categories/{categoryId}/permanent", tempCatId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        // 18. Admin-only line discount/price override, checkout round-off, customer ledger & bulk missing photos
        JsonNode adminCustomOrder = postJson("/orders", tokenA, Map.of(
                "customerName", "Kiran",
                "phoneNumber", "9876543211",
                "paymentMethod", "CASH",
                "applyRoundOff", true,
                "cartItems", List.of(Map.of(
                        "itemId", itemAId,
                        "name", "Vitamin C Strip",
                        "price", 150,
                        "customUnitPrice", 149.40,
                        "lineDiscountAmount", 10.0,
                        "quantity", 1
                ))
        ), 201);
        assertEquals(Math.round(adminCustomOrder.path("grandTotal").asDouble()),
                adminCustomOrder.path("grandTotal").asDouble());

        // Cashier cannot override unit price or apply line discount
        mockMvc.perform(post("/orders")
                        .header("Authorization", "Bearer " + meeraToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "customerName", "Cashier Test",
                                "phoneNumber", "9822223333",
                                "paymentMethod", "CASH",
                                "cartItems", List.of(Map.of(
                                        "itemId", itemBId,
                                        "name", "USB-C Fast Cable",
                                        "price", 499,
                                        "lineDiscountAmount", 50.0,
                                        "quantity", 1
                                ))
                        ))))
                .andExpect(status().isBadRequest());

        JsonNode ledger = getJson("/customers/9876543211/orders", tokenA);
        assertTrue(ledger.path("orders").isArray() && ledger.path("orders").size() >= 2);
        assertEquals("9876543211", ledger.path("customer").path("phoneNumber").asText());

        mockMvc.perform(post("/admin/items/generate-missing-images")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").isNumber());

        mockMvc.perform(post("/admin/categories/generate-missing-images")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").isNumber());

        // 19. HSN code + GSTR-1 tax slab report & Cash Shift X/Z-Report with store isolation
        String hsnItemId = addItem(tokenA, Map.of(
                "name", "HSN Wellness Pack",
                "sku", "HSN-VIT-001",
                "hsnCode", "300490",
                "price", 200,
                "categoryId", catAId,
                "stockQuantity", 10,
                "lowStockThreshold", 2,
                "gstRate", 12
        )).path("itemId").asText();

        JsonNode openShift = postJson("/shifts/open", tokenA, Map.of(
                "openingCash", 1000.0,
                "notes", "Morning counter"
        ), 200);
        assertEquals("OPEN", openShift.path("status").asText());

        postJson("/orders", tokenA, Map.of(
                "customerName", "GSTR Customer",
                "phoneNumber", "9876543211",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", hsnItemId,
                        "name", "HSN Wellness Pack",
                        "price", 200,
                        "quantity", 1
                ))
        ), 201);

        JsonNode liveXReport = getJson("/shifts/current", tokenA);
        assertTrue(liveXReport.path("cashSales").asDouble() >= 224.0);
        assertTrue(liveXReport.path("expectedCash").asDouble() >= 1224.0);

        JsonNode closedZReport = postJson("/shifts/close", tokenA, Map.of(
                "actualCash", 1200.0,
                "notes", "End of shift"
        ), 200);
        assertEquals("CLOSED", closedZReport.path("status").asText());
        assertTrue(closedZReport.path("variance").asDouble() < 0.0);
        assertFalse(closedZReport.path("aiWatchdogNote").asText().isBlank());

        JsonNode shiftsB = getJson("/shifts", tokenB);
        assertEquals(0, shiftsB.size());

        JsonNode gstReport = getJson("/orders/gst-report", tokenA);
        assertTrue(gstReport.path("completedOrders").asInt() >= 1);
        assertTrue(gstReport.path("slabSummary").isArray() && gstReport.path("slabSummary").size() >= 1);
        assertTrue(gstReport.path("hsnSummary").toString().contains("300490"));

        // Batch, Expiry, Multi-Unit Conversion & AI Advisor / Upsell
        String batchItemJson = objectMapper.writeValueAsString(Map.ofEntries(
                Map.entry("name", "Expiry Milk Carton"),
                Map.entry("price", 30),
                Map.entry("categoryId", catAId),
                Map.entry("description", "Fresh milk"),
                Map.entry("sku", "MILK-B12"),
                Map.entry("batchNumber", "BATCH-12"),
                Map.entry("expiryDate", java.time.LocalDate.now().plusDays(5).toString()),
                Map.entry("baseUnit", "pcs"),
                Map.entry("packUnit", "Box"),
                Map.entry("unitsPerPack", 12),
                Map.entry("stockQuantity", 36),
                Map.entry("gstRate", 5)
        ));
        MvcResult batchRes = mockMvc.perform(multipart("/admin/items")
                        .file(new MockMultipartFile("item", "", "application/json", batchItemJson.getBytes()))
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andReturn();
        String batchItemId = objectMapper.readTree(batchRes.getResponse().getContentAsString()).path("itemId").asText();

        JsonNode expiring = getJson("/items/expiring?days=30", tokenA);
        assertTrue(expiring.toString().contains("BATCH-12"));
        assertTrue(expiring.toString().contains("EXPIRING_SOON"));

        JsonNode expiryAdvice = getJson("/ai/expiry-advisor?days=30", tokenA);
        assertFalse(expiryAdvice.path("advice").asText().isBlank());

        JsonNode packOrder = postJson("/orders", tokenA, Map.of(
                "customerName", "Pack Buyer",
                "phoneNumber", "9876543212",
                "paymentMethod", "CASH",
                "cartItems", List.of(Map.of(
                        "itemId", batchItemId,
                        "name", "Expiry Milk Carton",
                        "price", 360,
                        "quantity", 2,
                        "soldInPack", true
                ))
        ), 201);
        assertEquals("Box", packOrder.path("items").get(0).path("unitLabel").asText());
        assertEquals(12, packOrder.path("items").get(0).path("packMultiplier").asInt());

        JsonNode itemsAfterPack = getJson("/items", tokenA);
        int remainingMilkStock = -1;
        for (JsonNode it : itemsAfterPack) {
            if (batchItemId.equals(it.path("itemId").asText())) {
                remainingMilkStock = it.path("stockQuantity").asInt();
            }
        }
        assertEquals(12, remainingMilkStock);

        JsonNode upsell = postJson("/ai/upsell", tokenA, Map.of("itemIds", List.of(batchItemId)), 200);
        assertTrue(upsell.path("suggestions").isArray() && upsell.path("suggestions").size() >= 1);
    }

    private JsonNode postJson(String url, Map<String, Object> body, int expectedStatus) throws Exception {
        return postJson(url, null, body, expectedStatus);
    }

    private JsonNode postJson(String url, String token, Map<String, Object> body, int expectedStatus) throws Exception {
        var req = post(url)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        MvcResult result = mockMvc.perform(req)
                .andExpect(status().is(expectedStatus))
                .andReturn();
        String raw = result.getResponse().getContentAsString();
        return raw.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(raw);
    }

    private JsonNode getJson(String url, String token) throws Exception {
        MvcResult result = mockMvc.perform(get(url)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode addItem(String token, Map<String, Object> itemPayload) throws Exception {
        MockMultipartFile itemPart = new MockMultipartFile(
                "item", "", "application/json",
                objectMapper.writeValueAsString(itemPayload).getBytes(StandardCharsets.UTF_8));
        MvcResult result = mockMvc.perform(multipart("/admin/items")
                        .file(itemPart)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode createStore(String storeId, String storeCode, String shopName, String shopType,
                                 String email, String ownerName, String storeEmail, String phone,
                                 String address, String upiVpa, String receiptFooter) {
        String recoveryCode = "RECOVER-" + storeCode;
        storeSettingsRepository.save(StoreSettingsEntity.builder().storeId(storeId).storeCode(storeCode)
                .shopName(shopName).shopType(shopType).email(storeEmail).phone(phone).address(address)
                .upiVpa(upiVpa).receiptFooter(receiptFooter)
                .recoveryCodeHash(passwordEncoder.encode(recoveryCode)).build());
        UserEntity admin = saveUser(storeId, email, ownerName, "ROLE_ADMIN", true);
        CategoryEntity category = CategoryEntity.builder().categoryId("cat-" + storeId).storeId(storeId)
                .name(shopType + " Test").bgColor("#198754").imgUrl("").build();
        categoryRepository.save(category);
        return objectMapper.valueToTree(Map.of("storeId", storeId, "storeCode", storeCode,
                "shopName", shopName, "shopType", shopType, "userId", admin.getUserId(),
                "accessApproved", true, "recoveryCode", recoveryCode));
    }

    private UserEntity saveUser(String storeId, String email, String name, String role, boolean approved) {
        return userRepository.save(UserEntity.builder().userId(java.util.UUID.randomUUID().toString())
                .storeId(storeId).email(email).name(name).role(role).accessApproved(approved)
                .initialAdmin("ROLE_ADMIN".equals(role)).password(passwordEncoder.encode("Password123"))
                .authVersion(0).build());
    }
}
