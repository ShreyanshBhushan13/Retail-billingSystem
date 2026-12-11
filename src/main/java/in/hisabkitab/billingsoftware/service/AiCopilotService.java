package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.CategoryResponse;
import in.hisabkitab.billingsoftware.io.DashboardResponse;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiCopilotService {

    private final GeminiService geminiService;
    private final OrderService orderService;
    private final ItemService itemService;
    private final CategoryService categoryService;
    private final CustomerService customerService;
    private final StoreSettingsService storeSettingsService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public Map<String, Object> askStoreCopilot(String question) {
        return askStoreCopilot(question, "English");
    }

    public Map<String, Object> askStoreCopilot(String question, String language) {
        if (question == null || question.isBlank()) {
            throw new BusinessException("Question cannot be empty");
        }
        String targetLang = normalizeLanguage(language);
        Map<String, Object> storeContext = buildLiveStoreContext();

        try {
            String contextJson = objectMapper.writeValueAsString(storeContext);
            String prompt = """
                    You are an AI Retail Store Copilot for an Indian retail billing POS system (currency INR ₹).
                    Respond naturally in %s language.
                    You can answer BOTH:
                    1. Questions about this store's inventory, prices, categories, stock, GST, loyalty, store profile, orders, and revenue using the Live Store Context below.
                       - ALWAYS treat "inventoryCatalog" and "categories" as the exact source of truth for current products, prices, stock, SKUs, and descriptions.
                       - "topSellingItems30d" is historical 30-day sales and may contain older archived/deleted products; NEVER claim an item is in current inventory unless it is present in "inventoryCatalog".
                    2. General retail, Indian GST, math, or business questions.
                    Do not invent store numbers or products. Format clearly with plain text and bullet hyphens (-) when listing items.

                    Live Store Context:
                    %s

                    Owner Question: %s
                    """.formatted(targetLang, contextJson, question.trim());

            String answer;
            String source = "gemini";
            try {
                answer = geminiService.generateText(prompt);
            } catch (RuntimeException ex) {
                log.warn("Gemini copilot unavailable ({}); serving live store fallback.", ex.getClass().getSimpleName());
                answer = buildLocalStoreFallbackAnswer(question, storeContext);
                source = "live-store-fallback";
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("question", question.trim());
            result.put("answer", answer);
            result.put("actions", buildSuggestedActions(question, answer, storeContext));
            result.put("language", targetLang);
            result.put("source", source);
            result.put("generatedAt", LocalDateTime.now().toString());
            result.put("geminiConfigured", geminiService.isConfigured());
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("The AI response could not be generated. Please try again.");
        }
    }

    public Map<String, Object> chatMultimodal(MultipartFile file, String question, String history) {
        return chatMultimodal(file, question, history, "English");
    }

    public Map<String, Object> chatMultimodal(MultipartFile file, String question, String history, String language) {
        boolean hasFile = file != null && !file.isEmpty();
        boolean hasQuestion = question != null && !question.isBlank();
        if (!hasFile && !hasQuestion) {
            throw new BusinessException("Please enter a question, speak via voice, or attach an image/camera snapshot.");
        }
        String targetLang = normalizeLanguage(language);
        Map<String, Object> storeContext = buildLiveStoreContext();

        try {
            String contextJson = objectMapper.writeValueAsString(storeContext);
            String userPrompt = hasQuestion ? question.trim() : "Describe what is in this image and how it relates to retail/billing or useful product info.";
            String prompt = """
                    You are an intelligent multilingual AI Assistant embedded in an Indian Retail POS Billing app (HisabKitab).
                    IMPORTANT: Write your entire response in %s language (even if the prompt or metrics are in English, unless the user explicitly asks for another language).
                    You can answer BOTH:
                    1. Store-based questions (current inventory items, exact item prices, GST rates, stock quantities, SKUs, item descriptions, categories, shop profile/contact/UPI, loyalty rules, orders, and revenue from the Live Store Context JSON below).
                       - ALWAYS treat "inventoryCatalog" and "categories" as the authoritative source of truth for current products in this store.
                       - Note: "topSellingItems30d" is historical sales and may include items that were later removed; NEVER claim an item is currently in the catalog unless it appears in "inventoryCatalog".
                    2. General questions (business tips, Indian GST rules, math, product advice, general knowledge, or analyzing uploaded/camera images).

                    %sLive Store Context:
                    %s

                    User Message: %s
                    Provide a clear, concise, helpful answer in %s.
                    """.formatted(
                    targetLang,
                    (history != null && !history.isBlank()) ? "Recent Conversation:\n" + history.trim() + "\n\n" : "",
                    contextJson,
                    userPrompt,
                    targetLang);

            String answer;
            String source = "gemini";
            try {
                answer = hasFile
                        ? geminiService.generateTextFromImage(prompt, file.getBytes(), file.getContentType())
                        : geminiService.generateText(prompt);
            } catch (RuntimeException ex) {
                if (hasFile) {
                    throw ex;
                }
                log.warn("Gemini chat unavailable ({}); serving live store fallback.", ex.getClass().getSimpleName());
                answer = buildLocalStoreFallbackAnswer(userPrompt, storeContext);
                source = "live-store-fallback";
            }

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("question", userPrompt);
            result.put("answer", answer);
            result.put("actions", buildSuggestedActions(userPrompt, answer, storeContext));
            result.put("language", targetLang);
            result.put("source", source);
            result.put("hasImage", hasFile);
            result.put("generatedAt", LocalDateTime.now().toString());
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("The AI response could not be generated. Please try again.");
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, String>> buildSuggestedActions(String question, String answer, Map<String, Object> storeContext) {
        String combined = ((question == null ? "" : question) + " " + (answer == null ? "" : answer)).toLowerCase(Locale.ROOT);
        List<Map<String, String>> actions = new ArrayList<>();
        List<Map<String, Object>> lowStock = (List<Map<String, Object>>) storeContext.getOrDefault("lowStockItems", List.of());

        if (!lowStock.isEmpty() && (combined.contains("low stock") || combined.contains("restock") || combined.contains("stock") || combined.contains("reorder"))) {
            actions.add(Map.of("label", "Manage Low-Stock Items", "route", "/items"));
        }
        if (combined.contains("forecast") || combined.contains("demand") || combined.contains("predict") || combined.contains("restock")) {
            actions.add(Map.of("label", "Open Demand Forecast", "route", "/forecast"));
        }
        if (combined.contains("order") || combined.contains("sales") || combined.contains("revenue") || combined.contains("refund")) {
            actions.add(Map.of("label", "View Orders", "route", "/orders"));
        }
        if (combined.contains("price") || combined.contains("bill") || combined.contains("cart") || combined.contains("gst")) {
            actions.add(Map.of("label", "Open POS Billing", "route", "/explore"));
        }
        return actions.stream().limit(3).toList();
    }

    @SuppressWarnings("unchecked")
    private String buildLocalStoreFallbackAnswer(String question, Map<String, Object> storeContext) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        List<Map<String, Object>> catalog = (List<Map<String, Object>>) storeContext.getOrDefault("inventoryCatalog", List.of());
        List<Map<String, Object>> lowStock = (List<Map<String, Object>>) storeContext.getOrDefault("lowStockItems", List.of());
        Map<String, Object> profile = (Map<String, Object>) storeContext.getOrDefault("storeProfile", Map.of());

        List<Map<String, Object>> matchedItems = catalog.stream()
                .filter(item -> {
                    String name = String.valueOf(item.getOrDefault("name", "")).toLowerCase(Locale.ROOT);
                    String sku = String.valueOf(item.getOrDefault("sku", "")).toLowerCase(Locale.ROOT);
                    if (!name.isBlank() && q.contains(name)) return true;
                    if (!sku.isBlank() && q.contains(sku)) return true;
                    for (String token : name.split("\\s+")) {
                        if (token.length() >= 3 && q.contains(token)) return true;
                    }
                    return false;
                })
                .toList();

        if (!matchedItems.isEmpty()) {
            StringBuilder sb = new StringBuilder("Here is what is in your live store inventory:\n");
            for (Map<String, Object> item : matchedItems) {
                sb.append("- **").append(item.get("name")).append("**: Price ₹")
                        .append(item.get("priceINR")).append(", Stock: ").append(item.get("stock"))
                        .append(", GST: ").append(item.get("gstRate")).append("%");
                if (item.get("sku") != null && !String.valueOf(item.get("sku")).isBlank()) {
                    sb.append(" (SKU: ").append(item.get("sku")).append(")");
                }
                sb.append("\n");
            }
            return sb.toString().trim();
        }

        if (q.contains("low stock") || q.contains("restock") || q.contains("out of stock")) {
            if (lowStock.isEmpty()) {
                return "All " + catalog.size() + " catalog items are currently above their low-stock thresholds.";
            }
            StringBuilder sb = new StringBuilder("Low-stock items in your store:\n");
            for (Map<String, Object> item : lowStock) {
                sb.append("- **").append(item.get("name")).append("**: ").append(item.get("stock"))
                        .append(" left (threshold ").append(item.get("threshold")).append(")\n");
            }
            return sb.toString().trim();
        }

        if (q.contains("sales") || q.contains("revenue") || q.contains("earned") || q.contains("today")) {
            return String.format(
                    "Live Store Sales Summary:\n- Today's Sales: ₹%s (%s orders)\n- Total Completed Revenue: ₹%s\n- Active Catalog Items: %s",
                    storeContext.get("todaySalesINR"),
                    storeContext.get("todayOrders"),
                    storeContext.get("totalRevenueINR"),
                    storeContext.get("totalCatalogItems"));
        }

        if (q.contains("phone") || q.contains("address") || q.contains("email") || q.contains("upi") || q.contains("gstin") || q.contains("shop")) {
            return String.format(
                    "Store Profile (%s):\n- Phone: %s\n- Email: %s\n- Address: %s\n- UPI VPA: %s\n- GSTIN: %s",
                    profile.getOrDefault("shopName", "Store"),
                    profile.getOrDefault("storePhone", "Not configured"),
                    profile.getOrDefault("storeEmail", "Not configured"),
                    profile.getOrDefault("address", "Not configured"),
                    profile.getOrDefault("upiVpa", "Not configured"),
                    profile.getOrDefault("gstin", "Not configured"));
        }

        return String.format(
                "AI cloud response is temporarily busy, so here is your live store snapshot:\n- Shop: %s\n- Active Products: %s\n- Today's Sales: ₹%s (%s orders)\n- Low-Stock Alerts: %s",
                profile.getOrDefault("shopName", "Store"),
                catalog.size(),
                storeContext.get("todaySalesINR"),
                storeContext.get("todayOrders"),
                lowStock.size());
    }

    private Map<String, Object> buildLiveStoreContext() {
        DashboardResponse analytics = orderService.getDashboardAnalytics();
        List<ItemResponse> allItems = itemService.fetchItems();
        List<CategoryResponse> allCategories = categoryService.read();
        StoreSettingsEntity shop = storeSettingsService.getSettings();

        Map<String, Object> storeProfile = new LinkedHashMap<>();
        storeProfile.put("shopName", shop.getShopName());
        storeProfile.put("shopType", shop.getShopType());
        storeProfile.put("tagline", shop.getTagline());
        storeProfile.put("storeEmail", shop.getEmail() != null ? shop.getEmail() : "Not configured");
        storeProfile.put("storePhone", shop.getPhone() != null ? shop.getPhone() : "Not configured");
        storeProfile.put("address", shop.getAddress() != null ? shop.getAddress() : "Not configured");
        storeProfile.put("gstin", shop.getGstin() != null ? shop.getGstin() : "Not configured");
        storeProfile.put("upiVpa", shop.getUpiVpa());
        storeProfile.put("loyaltyEnabled", Boolean.TRUE.equals(shop.getLoyaltyEnabled()));
        storeProfile.put("loyaltyEarnPercent", shop.getLoyaltyEarnPercent());
        storeProfile.put("loyaltyPointValue", shop.getLoyaltyPointValue());
        storeProfile.put("loyaltyMinOrderAmount", shop.getLoyaltyMinOrderAmount());

        List<Map<String, Object>> categoryRows = allCategories.stream()
                .map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", c.getName());
                    m.put("description", c.getDescription() != null ? c.getDescription() : "");
                    m.put("itemCount", c.getItems());
                    return m;
                })
                .toList();

        List<Map<String, Object>> inventoryCatalog = allItems.stream()
                .map(i -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", i.getName());
                    m.put("sku", i.getSku() != null ? i.getSku() : "");
                    m.put("category", i.getCategoryName() != null ? i.getCategoryName() : "");
                    m.put("priceINR", i.getPrice());
                    m.put("gstRate", i.getGstRate());
                    m.put("stock", i.getStockQuantity());
                    m.put("lowStockThreshold", i.getLowStockThreshold());
                    m.put("inStock", i.getStockQuantity() != null && i.getStockQuantity() > 0);
                    m.put("description", i.getDescription() != null ? i.getDescription() : "");
                    return m;
                })
                .toList();

        Map<String, Object> storeContext = new LinkedHashMap<>();
        storeContext.put("storeProfile", storeProfile);
        storeContext.put("categories", categoryRows);
        storeContext.put("inventoryCatalog", inventoryCatalog);
        storeContext.put("totalCatalogItems", allItems.size());
        storeContext.put("lowStockItems", analytics.getLowStockItems().stream()
                .map(i -> Map.of(
                        "name", i.getName(),
                        "sku", i.getSku() != null ? i.getSku() : "",
                        "stock", i.getStockQuantity(),
                        "threshold", i.getLowStockThreshold(),
                        "priceINR", i.getPrice()))
                .toList());
        storeContext.put("todaySalesINR", analytics.getTodaySales());
        storeContext.put("todayOrders", analytics.getTodayOrderCount());
        storeContext.put("totalRevenueINR", analytics.getTotalRevenue());
        storeContext.put("salesLast7Days", analytics.getSalesLast7Days());
        storeContext.put("paymentBreakdown30d", analytics.getPaymentBreakdown());
        storeContext.put("topSellingItems30d", analytics.getTopSellingItems());
        storeContext.put("topCustomersCount", customerService.getTopCustomers().size());
        return storeContext;
    }

    public Map<String, Object> generateRestockPlan() {
        return generateRestockPlan("English");
    }

    public Map<String, Object> generateRestockPlan(String language) {
        String targetLang = normalizeLanguage(language);
        DashboardResponse analytics = orderService.getDashboardAnalytics();
        List<ItemResponse> items = itemService.fetchItems();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("lowStockItems", analytics.getLowStockItems().stream()
                .map(i -> Map.of(
                        "name", i.getName(),
                        "category", i.getCategoryName() != null ? i.getCategoryName() : "",
                        "currentStock", i.getStockQuantity(),
                        "threshold", i.getLowStockThreshold(),
                        "price", i.getPrice()))
                .toList());
        payload.put("topSellingItems30d", analytics.getTopSellingItems());
        payload.put("totalItemsCount", items.size());

        try {
            String prompt = """
                    You are an inventory planner for a retail store.
                    Write "summary" and every "reason" field in %s language (keep JSON keys and "urgencyLevel" enum values in English).
                    Based on low-stock items and 30-day sales velocity below, return a JSON object with this exact schema:
                    {
                      "urgencyLevel": "HIGH" | "MEDIUM" | "LOW",
                      "summary": "Brief 1-2 sentence inventory health overview in %s",
                      "recommendations": [
                        {
                          "itemName": "string",
                          "currentStock": number,
                          "suggestedReorderQty": number,
                          "reason": "short actionable reason in %s"
                        }
                      ]
                    }

                    Inventory & Sales Data:
                    """.formatted(targetLang, targetLang, targetLang) + objectMapper.writeValueAsString(payload);

            String json = geminiService.generateJson(prompt);
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            List<Map<String, Object>> recs = analytics.getLowStockItems().stream()
                    .map(i -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        int reorder = Math.max(10, (i.getLowStockThreshold() != null ? i.getLowStockThreshold() : 5) * 3 - (i.getStockQuantity() != null ? i.getStockQuantity() : 0));
                        m.put("itemName", i.getName());
                        m.put("currentStock", i.getStockQuantity());
                        m.put("suggestedReorderQty", reorder);
                        m.put("reason", "Below threshold of " + i.getLowStockThreshold() + " units");
                        return m;
                    })
                    .toList();
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("urgencyLevel", recs.isEmpty() ? "LOW" : "HIGH");
            fallback.put("summary", recs.isEmpty()
                    ? "All catalog items are currently above minimum stock thresholds."
                    : recs.size() + " item(s) are at or below low-stock thresholds and should be reordered.");
            fallback.put("recommendations", recs);
            fallback.put("source", "live-metrics-fallback");
            return fallback;
        }
    }

    public Map<String, Object> autofillItem(MultipartFile file, String itemName, String categoryName, String language) {
        boolean hasFile = file != null && !file.isEmpty();
        boolean hasName = itemName != null && !itemName.isBlank();
        if (!hasFile && !hasName) {
            throw new BusinessException("Upload a product photo or enter an item name to use AI Auto-Fill");
        }

        try {
            List<Map<String, String>> existingCatalog = itemService.fetchItems().stream()
                    .map(item -> Map.of(
                            "name", item.getName() == null ? "" : item.getName(),
                            "sku", item.getSku() == null ? "" : item.getSku()))
                    .toList();
            String safeLanguage = (language == null || language.isBlank()) ? "English" : language.trim();
            String prompt = """
                    Determine the product's SKU, applicable GST percentage, and a concise 1-2 sentence retail catalog description
                    for an Indian retail billing catalog.
                    Use the supplied product name and/or image as the product identity. Use the existing catalog only
                    to avoid returning an SKU already in use. Write "suggestedDescription" in %s. Do not suggest or
                    change product name, category, price, stock, or any other field.
                    Schema: {"suggestedSku": string, "suggestedGstRate": number, "suggestedDescription": string}
                    Product name: %s
                    Selected category (context only): %s
                    Existing catalog (name and SKU): %s
                    """.formatted(
                    safeLanguage,
                    hasName ? itemName.trim() : "",
                    categoryName == null ? "" : categoryName.trim(),
                    objectMapper.writeValueAsString(existingCatalog));

            String json = hasFile
                    ? geminiService.generateJsonFromImage(prompt, file.getBytes(), file.getContentType())
                    : geminiService.generateJson(prompt);
            Map<String, Object> response = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            String suggestedSku = String.valueOf(response.getOrDefault("suggestedSku", "")).trim().toUpperCase();
            if (suggestedSku.isBlank()) {
                throw new BusinessException("AI did not return an SKU. Review the item name or photo and try again.");
            }
            double suggestedGstRate = parseSafeGst(response.get("suggestedGstRate"));
            String suggestedDescription = String.valueOf(response.getOrDefault("suggestedDescription", "")).trim();

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("suggestedSku", suggestedSku);
            result.put("suggestedGstRate", suggestedGstRate);
            result.put("suggestedDescription", suggestedDescription);
            result.put("source", "gemini");
            if (hasFile) {
                result.put("imageSource", "uploaded");
            } else {
                attachGeneratedItemImage(result, itemName.trim());
            }
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Product suggestions could not be generated. Please try again.");
        }
    }

    private void attachGeneratedItemImage(Map<String, Object> result, String itemName) {
        String safeName = itemName == null || itemName.isBlank() ? "retail product" : itemName.trim();
        if (safeName.length() > 120) {
            safeName = safeName.substring(0, 120);
        }
        String prompt = """
                Create a clean square product catalog image for an Indian retail POS listing.
                Product: %s.
                Show one recognizable product centered on a plain white studio background, with soft lighting and no extra objects.
                Do not add text, logos, labels, claims, or any barcode. The result is an illustrative AI-generated product image,
                not a verified photograph of the exact packaged product.
                """.formatted(safeName);
        try {
            GeminiService.GeneratedImage generated = geminiService.generateImage(prompt);
            result.put("generatedImageBase64", generated.base64());
            result.put("generatedImageMimeType", generated.mimeType());
            result.put("imageSource", "gemini-generated");
        } catch (Exception e) {
            log.warn("Gemini product image generation failed ({})", e.getClass().getSimpleName());
            result.put("imageSource", "unavailable");
        }
    }

    private String normalizeLanguage(String language) {
        return (language == null || language.isBlank()) ? "English" : language.trim();
    }

    private double parseSafeGst(Object raw) {
        String value = String.valueOf(raw == null ? "" : raw).replace("%", "").trim();
        try {
            double rate = Double.parseDouble(value);
            if (Double.isFinite(rate) && rate >= 0 && rate <= 100) {
                return rate;
            }
        } catch (NumberFormatException ignored) {
            // Reject invalid AI output rather than inserting a guessed rate.
        }
        throw new BusinessException("AI did not return a valid GST percentage. Please try again.");
    }
}
