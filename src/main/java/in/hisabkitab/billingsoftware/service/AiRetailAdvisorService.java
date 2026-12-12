package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AiRetailAdvisorService {

    private final ItemService itemService;
    private final ItemRepository itemRepository;
    private final GeminiService geminiService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public Map<String, Object> getExpiryMarkdownAdvice(int days) {
        List<ItemResponse> expiring = itemService.fetchExpiringItems(days);
        if (expiring.isEmpty()) {
            return Map.of(
                    "items", List.of(),
                    "advice", "No items are expired or expiring within the next " + days + " days.",
                    "source", "local"
            );
        }

        List<Map<String, Object>> itemSummaries = expiring.stream()
                .limit(12)
                .map(it -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("itemId", it.getItemId());
                    m.put("name", it.getName());
                    m.put("batchNumber", it.getBatchNumber());
                    m.put("expiryDate", it.getExpiryDate() != null ? it.getExpiryDate().toString() : null);
                    m.put("daysToExpiry", it.getDaysToExpiry());
                    m.put("expiryStatus", it.getExpiryStatus());
                    m.put("stockQuantity", it.getStockQuantity());
                    m.put("price", it.getPrice());
                    m.put("suggestedDiscountPercent", recommendDiscountPercent(it.getDaysToExpiry()));
                    return m;
                })
                .toList();

        String advice = null;
        String source = "local";
        if (geminiService.isConfigured()) {
            try {
                String catalogLines = itemSummaries.stream()
                        .map(m -> "- %s (Batch: %s, DaysLeft: %s, Stock: %s, Price: ₹%s)".formatted(
                                m.get("name"),
                                m.get("batchNumber") != null ? m.get("batchNumber") : "N/A",
                                m.get("daysToExpiry"),
                                m.get("stockQuantity"),
                                m.get("price")))
                        .collect(Collectors.joining("\n"));
                String prompt = """
                        You are an Indian retail store assistant. Give 2-3 short, practical markdown/bundle tips in plain English (max 60 words total) to clear these near-expiry items before loss:
                        %s
                        """.formatted(catalogLines);
                String aiText = geminiService.generateText(prompt);
                if (aiText != null && !aiText.isBlank()) {
                    advice = aiText.trim();
                    source = "gemini";
                }
            } catch (RuntimeException ignored) {
                // Fall back to deterministic summary below
            }
        }

        if (advice == null) {
            long expiredCount = expiring.stream().filter(i -> "EXPIRED".equals(i.getExpiryStatus())).count();
            long soonCount = expiring.size() - expiredCount;
            ItemResponse top = expiring.get(0);
            int pct = recommendDiscountPercent(top.getDaysToExpiry());
            advice = (expiredCount > 0 ? expiredCount + " expired item(s) should be removed from shelves immediately. " : "")
                    + (soonCount > 0
                    ? soonCount + " item(s) expire within " + days + " days — start with " + pct + "% clearance markdown on " + top.getName() + "."
                    : "");
        }

        return Map.of(
                "items", itemSummaries,
                "advice", advice.trim(),
                "source", source
        );
    }

    @Transactional(readOnly = true)
    public Map<String, Object> suggestCartUpsell(List<String> cartItemIds) {
        if (cartItemIds == null || cartItemIds.isEmpty()) {
            return Map.of("suggestions", List.of(), "source", "local");
        }
        Set<String> inCart = new HashSet<>(cartItemIds);
        String storeId = StoreContext.getStoreId();
        List<ItemEntity> active = itemRepository.findActiveItemsByStoreId(storeId);

        List<ItemEntity> cartEntities = active.stream()
                .filter(it -> inCart.contains(it.getItemId()))
                .toList();
        Set<String> cartCategories = cartEntities.stream()
                .map(it -> it.getCategory() != null ? it.getCategory().getName() : "")
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());

        List<ItemEntity> candidates = active.stream()
                .filter(it -> !inCart.contains(it.getItemId()))
                .filter(it -> it.getStockQuantity() != null && it.getStockQuantity() > 0)
                .sorted(Comparator.comparingInt(it -> {
                    String cat = it.getCategory() != null ? it.getCategory().getName() : "";
                    return cartCategories.contains(cat) ? 0 : 1;
                }))
                .limit(20)
                .toList();

        if (candidates.isEmpty()) {
            return Map.of("suggestions", List.of(), "source", "local");
        }

        if (geminiService.isConfigured() && candidates.size() >= 2) {
            try {
                String cartNames = cartEntities.stream().map(ItemEntity::getName).collect(Collectors.joining(", "));
                String candidateLines = candidates.stream()
                        .limit(12)
                        .map(it -> "%s | %s | ₹%s".formatted(it.getItemId(), it.getName(), it.getPrice()))
                        .collect(Collectors.joining("\n"));
                String prompt = """
                        Customer cart has: %s.
                        Pick up to 2 complementary add-on items from ONLY this store list (return JSON array of objects with itemId and short 4-word reason):
                        %s
                        JSON only: [{"itemId":"...","reason":"..."}]
                        """.formatted(cartNames, candidateLines);
                String json = geminiService.generateJson(prompt);
                List<Map<String, String>> parsed = objectMapper.readValue(json, new TypeReference<>() {});
                Map<String, ItemEntity> byId = candidates.stream()
                        .collect(Collectors.toMap(ItemEntity::getItemId, it -> it, (a, b) -> a));
                List<Map<String, Object>> aiSuggestions = new ArrayList<>();
                for (Map<String, String> row : parsed) {
                    ItemEntity matched = byId.get(row.get("itemId"));
                    if (matched != null) {
                        aiSuggestions.add(toUpsellMap(matched, row.getOrDefault("reason", "Pairs well with cart")));
                    }
                    if (aiSuggestions.size() >= 2) break;
                }
                if (!aiSuggestions.isEmpty()) {
                    return Map.of("suggestions", aiSuggestions, "source", "gemini");
                }
            } catch (Exception ignored) {
                // Fall back to fast local matching below
            }
        }

        List<Map<String, Object>> fallback = candidates.stream()
                .limit(2)
                .map(it -> toUpsellMap(it, "Popular store add-on"))
                .toList();
        return Map.of("suggestions", fallback, "source", "local");
    }

    private Map<String, Object> toUpsellMap(ItemEntity it, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", it.getItemId());
        m.put("name", it.getName());
        m.put("price", it.getPrice());
        m.put("gstRate", it.getGstRate() != null ? it.getGstRate() : 5.0);
        m.put("stockQuantity", it.getStockQuantity());
        m.put("baseUnit", it.getBaseUnit() != null ? it.getBaseUnit() : "pcs");
        m.put("packUnit", it.getPackUnit());
        m.put("unitsPerPack", it.getUnitsPerPack() != null ? it.getUnitsPerPack() : 1);
        m.put("reason", reason);
        return m;
    }

    private int recommendDiscountPercent(Long daysToExpiry) {
        if (daysToExpiry == null) return 0;
        if (daysToExpiry < 0) return 100;
        if (daysToExpiry <= 3) return 50;
        if (daysToExpiry <= 7) return 30;
        if (daysToExpiry <= 15) return 20;
        return 10;
    }
}
