package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.entity.StockMovementEntity;
import in.hisabkitab.billingsoftware.io.InvoiceReceiveRequest;
import in.hisabkitab.billingsoftware.io.ItemResponse;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.io.PurchasePlanRequest;
import in.hisabkitab.billingsoftware.io.StockReceiptLine;
import in.hisabkitab.billingsoftware.io.VoiceCartRequest;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AiOperationsService {
    private static final int MAX_INVOICE_BYTES = 10 * 1024 * 1024;
    private static final Set<Double> VALID_GST_RATES = Set.of(0.0, 5.0, 12.0, 18.0, 28.0);

    private final GeminiService geminiService;
    private final ItemService itemService;
    private final ForecastService forecastService;
    private final OrderEntityRepository orderRepository;
    private final StockMovementService stockMovementService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public Map<String, Object> scanInvoice(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Choose an invoice image or PDF first");
        }
        if (file.getSize() > MAX_INVOICE_BYTES) {
            throw new BusinessException("Invoice must be 10 MB or smaller");
        }
        String mime = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!mime.startsWith("image/") && !"application/pdf".equals(mime)) {
            throw new BusinessException("Upload an invoice image or PDF");
        }

        try {
            List<ItemResponse> catalog = itemService.fetchItems();
            String prompt = """
                    Read this supplier invoice and return only JSON with this schema:
                    {"supplierName":"", "invoiceNumber":"", "invoiceDate":"", "lines":[
                      {"itemName":"", "sku":"", "quantity":0, "unitCost":0}
                    ]}
                    Extract printed values only. Do not invent missing values; use empty strings or 0.
                    Keep one row per invoice line. The catalog is for matching only; never change its values:
                    %s
                    """.formatted(objectMapper.writeValueAsString(catalog.stream()
                    .map(item -> Map.of("itemId", item.getItemId(), "name", safe(item.getName()), "sku", safe(item.getSku())))
                    .toList()));
            JsonNode root = objectMapper.readTree(geminiService.generateJsonFromImage(prompt, file.getBytes(), mime));
            List<Map<String, Object>> lines = new ArrayList<>();
            JsonNode extractedLines = root.path("lines");
            if (extractedLines.isArray()) {
                int index = 0;
                for (JsonNode line : extractedLines) {
                    String itemName = line.path("itemName").asText("").trim();
                    String sku = line.path("sku").asText("").trim();
                    int quantity = Math.max(0, Math.min(100_000, line.path("quantity").asInt(0)));
                    double unitCost = line.path("unitCost").asDouble(0.0);
                    if (!Double.isFinite(unitCost) || unitCost < 0) unitCost = 0.0;
                    ItemResponse match = matchCatalogItem(catalog, sku, itemName);
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("lineNumber", ++index);
                    row.put("itemName", itemName);
                    row.put("sku", sku);
                    row.put("quantity", quantity);
                    row.put("unitCost", roundMoney(unitCost));
                    row.put("itemId", match == null ? "" : match.getItemId());
                    row.put("matchedItemName", match == null ? "" : match.getName());
                    row.put("matchStatus", match == null ? "REVIEW" : "MATCHED");
                    lines.add(row);
                }
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("supplierName", root.path("supplierName").asText(""));
            result.put("invoiceNumber", root.path("invoiceNumber").asText(""));
            result.put("invoiceDate", root.path("invoiceDate").asText(""));
            result.put("lines", lines);
            result.put("reviewRequired", true);
            return result;
        } catch (BusinessException e) {
            throw e;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("The invoice could not be read. Check the file and try again.");
        }
    }

    public Map<String, Object> receiveInvoice(InvoiceReceiveRequest request) {
        if (request == null || request.getLines() == null || request.getLines().isEmpty()) {
            throw new BusinessException("Select at least one matched invoice line");
        }
        List<ItemResponse> received = itemService.receiveStock(request.getLines());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("supplierName", safe(request.getSupplierName()));
        result.put("invoiceNumber", safe(request.getInvoiceNumber()));
        result.put("receivedLineCount", request.getLines().size());
        result.put("updatedItems", received);
        result.put("message", "Stock received. Review the updated catalog quantities.");
        return result;
    }

    public Map<String, Object> getAnomalies() {
        LocalDate today = LocalDate.now();
        LocalDateTime since = today.minusDays(34).atStartOfDay();
        List<OrderEntity> orders = orderRepository.findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(
                in.hisabkitab.billingsoftware.Config.StoreContext.getStoreId(), since);
        Map<String, Integer> recentUnits = new HashMap<>();
        Map<String, Integer> baselineUnits = new HashMap<>();
        int refundedOrders7d = 0;
        for (OrderEntity order : orders) {
            if (order.getCreatedAt() == null || order.getPaymentDetails() == null) continue;
            LocalDate orderDate = order.getCreatedAt().toLocalDate();
            PaymentDetails.PaymentStatus status = order.getPaymentDetails().getStatus();
            if (status == PaymentDetails.PaymentStatus.REFUNDED && !orderDate.isBefore(today.minusDays(6))) {
                refundedOrders7d++;
            }
            if (status != PaymentDetails.PaymentStatus.COMPLETED) continue;
            for (OrderItemEntity line : order.getItems()) {
                if (line.getItemId() == null || line.getQuantity() == null) continue;
                if (!orderDate.isBefore(today.minusDays(6))) {
                    recentUnits.merge(line.getItemId(), line.getQuantity(), Integer::sum);
                } else if (!orderDate.isBefore(today.minusDays(34))) {
                    baselineUnits.merge(line.getItemId(), line.getQuantity(), Integer::sum);
                }
            }
        }

        List<Map<String, Object>> alerts = new ArrayList<>();
        for (ItemResponse item : itemService.fetchItems()) {
            int baseline = baselineUnits.getOrDefault(item.getItemId(), 0);
            int recent = recentUnits.getOrDefault(item.getItemId(), 0);
            double baselineDaily = baseline / 28.0;
            double recentDaily = recent / 7.0;
            if (baseline >= 8 && recent >= 5 && recentDaily >= baselineDaily * 2.5) {
                alerts.add(anomaly("DEMAND_SPIKE", "Sales spike: " + item.getName(),
                        recent + " units sold in 7 days vs " + baseline + " in the prior 28 days.", item.getItemId(), "MEDIUM"));
            } else if (baseline >= 8 && recentDaily <= baselineDaily * 0.25) {
                alerts.add(anomaly("DEMAND_DROP", "Sales drop: " + item.getName(),
                        recent + " units sold in 7 days vs " + baseline + " in the prior 28 days.", item.getItemId(), "MEDIUM"));
            }
        }
        if (refundedOrders7d >= 3) {
            alerts.add(anomaly("REFUND_SPIKE", "Refund activity increased",
                    refundedOrders7d + " orders were refunded in the last 7 days. Review the order history.", "", "HIGH"));
        }
        List<ItemResponse> lowStock = itemService.fetchLowStockItems();
        for (ItemResponse item : lowStock) {
            int stock = item.getStockQuantity() == null ? 0 : item.getStockQuantity();
            alerts.add(anomaly(stock <= 0 ? "OUT_OF_STOCK" : "LOW_STOCK",
                    (stock <= 0 ? "Out of stock: " : "Low stock: ") + item.getName(),
                    stock + " units remain; alert threshold is " + item.getLowStockThreshold() + ".",
                    item.getItemId(), stock <= 0 ? "HIGH" : "MEDIUM"));
        }
        alerts.sort(Comparator.comparing(alert -> "HIGH".equals(alert.get("severity")) ? 0 : 1));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("alerts", alerts.stream().limit(30).toList());
        result.put("stockUpdates", buildRecentStockUpdates());
        result.put("generatedAt", LocalDateTime.now().toString());
        result.put("evaluationWindowDays", 35);
        return result;
    }

    private List<Map<String, Object>> buildRecentStockUpdates() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(24);
        Set<String> trackedTypes = Set.of("ADJUSTMENT", "SUPPLIER_RECEIPT", "PURCHASE_ORDER_RECEIPT", "INITIAL_STOCK");
        Map<String, StockMovementEntity> latestByItem = new LinkedHashMap<>();
        for (StockMovementEntity movement : stockMovementService.recent(null, 30)) {
            if (movement.getItemId() == null || movement.getMovementType() == null) continue;
            if (!trackedTypes.contains(movement.getMovementType())) continue;
            if (movement.getCreatedAt() != null && movement.getCreatedAt().isBefore(cutoff)) continue;
            latestByItem.putIfAbsent(movement.getItemId(), movement);
            if (latestByItem.size() >= 3) break;
        }
        return latestByItem.values().stream()
                .map(m -> {
                    int delta = m.getQuantityDelta() != null ? m.getQuantityDelta() : 0;
                    String deltaText = delta >= 0 ? "+" + delta : String.valueOf(delta);
                    int after = m.getQuantityAfter() != null ? m.getQuantityAfter() : 0;
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("type", "STOCK_UPDATED");
                    entry.put("itemId", m.getItemId());
                    entry.put("movementId", m.getId());
                    entry.put("severity", "INFO");
                    entry.put("title", "Stock updated: " + safe(m.getItemName()));
                    entry.put("detail", deltaText + " units • Now " + after + " in stock");
                    entry.put("createdAt", m.getCreatedAt() != null ? m.getCreatedAt().toString() : "");
                    return entry;
                })
                .toList();
    }

    public Map<String, Object> generatePurchasePlan(PurchasePlanRequest request) {
        PurchasePlanRequest input = request == null ? new PurchasePlanRequest() : request;
        BigDecimal budget = input.getBudget();
        if (budget != null && budget.signum() < 0) throw new BusinessException("Budget cannot be negative");
        int leadTimeDays = input.getLeadTimeDays() == null ? 7 : input.getLeadTimeDays();
        if (leadTimeDays < 0 || leadTimeDays > 90) throw new BusinessException("Lead time must be between 0 and 90 days");

        Map<String, Object> forecast = forecastService.generateDemandForecastAndMarketInsights(false, input.getLanguage());
        Map<String, Map<String, Object>> forecastById = new HashMap<>();
        Object rawForecasts = forecast.get("itemForecasts");
        if (rawForecasts instanceof List<?> rows) {
            for (Object row : rows) {
                if (row instanceof Map<?, ?> map && map.get("itemId") != null) {
                    @SuppressWarnings("unchecked") Map<String, Object> typed = (Map<String, Object>) map;
                    forecastById.put(String.valueOf(map.get("itemId")), typed);
                }
            }
        }

        List<ItemResponse> items = itemService.fetchItems();
        List<ItemResponse> priorityOrder = new ArrayList<>(items);
        priorityOrder.sort(Comparator.comparingDouble(item -> {
            Object days = forecastById.getOrDefault(item.getItemId(), Map.of()).get("daysUntilStockout");
            return days instanceof Number number ? number.doubleValue() : 999.0;
        }));
        BigDecimal remainingBudget = budget;
        BigDecimal estimatedSpend = BigDecimal.ZERO;
        List<Map<String, Object>> recommendations = new ArrayList<>();
        List<String> missingCostItems = new ArrayList<>();
        int coverageDays = leadTimeDays + 14;

        for (ItemResponse item : priorityOrder) {
            Map<String, Object> estimate = forecastById.getOrDefault(item.getItemId(), Map.of());
            int stock = item.getStockQuantity() == null ? 0 : item.getStockQuantity();
            int threshold = item.getLowStockThreshold() == null ? 5 : item.getLowStockThreshold();
            int predicted30 = estimate.get("predictedNext30Days") instanceof Number n ? n.intValue() : 0;
            double dailyDemand = predicted30 / 30.0;
            int targetStock = (int) Math.ceil(dailyDemand * coverageDays) + threshold;
            int needed = Math.max(0, targetStock - stock);
            if (needed == 0) continue;

            BigDecimal unitCost = item.getPurchaseCost();
            int suggested = needed;
            String budgetNote = "Within suggested quantity";
            BigDecimal lineSpend = null;
            if (unitCost == null || unitCost.signum() <= 0) {
                suggested = budget == null ? needed : 0;
                missingCostItems.add(item.getName());
                budgetNote = budget == null ? "Add purchase cost for spend estimate" : "Add purchase cost to apply budget";
            } else {
                if (remainingBudget != null) {
                    suggested = Math.min(needed, remainingBudget.divideToIntegralValue(unitCost).intValue());
                    budgetNote = suggested == needed ? "Within budget" : suggested == 0 ? "Over budget" : "Quantity reduced to fit budget";
                }
                lineSpend = unitCost.multiply(BigDecimal.valueOf(suggested)).setScale(2, java.math.RoundingMode.HALF_UP);
                estimatedSpend = estimatedSpend.add(lineSpend);
                if (remainingBudget != null) remainingBudget = remainingBudget.subtract(lineSpend).max(BigDecimal.ZERO);
            }

            Map<String, Object> recommendation = new LinkedHashMap<>();
            recommendation.put("itemId", item.getItemId());
            recommendation.put("itemName", item.getName());
            recommendation.put("currentStock", stock);
            recommendation.put("targetStock", targetStock);
            recommendation.put("neededQuantity", needed);
            recommendation.put("suggestedQuantity", suggested);
            recommendation.put("unitCost", unitCost);
            recommendation.put("estimatedSpend", lineSpend);
            recommendation.put("daysUntilStockout", estimate.getOrDefault("daysUntilStockout", 99.0));
            recommendation.put("budgetNote", budgetNote);
            recommendations.add(recommendation);
        }

        String summary = "Purchase quantities are based on demand estimates for " + coverageDays + " days of coverage.";
        try {
            String prompt = "Summarize this calculated purchase plan in two short sentences. Do not alter quantities or costs. "
                    + "Mention that every item needs human approval. Data: "
                    + objectMapper.writeValueAsString(Map.of("coverageDays", coverageDays, "budget", budget == null ? "not set" : budget,
                    "estimatedSpend", estimatedSpend, "recommendations", recommendations));
            summary = geminiService.generateText(prompt).trim();
        } catch (Exception ignored) {
            // The deterministic plan remains usable if Gemini is unavailable.
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("summary", summary);
        result.put("budget", budget);
        result.put("estimatedSpend", estimatedSpend);
        result.put("remainingBudget", remainingBudget);
        result.put("leadTimeDays", leadTimeDays);
        result.put("coverageDays", coverageDays);
        result.put("recommendations", recommendations);
        result.put("missingPurchaseCostItems", missingCostItems);
        result.put("forecastAccuracyPercent", forecast.get("forecastAccuracyPercent"));
        result.put("requiresApproval", true);
        return result;
    }

    public Map<String, Object> auditCatalog() {
        List<ItemResponse> items = itemService.fetchItems();
        List<Map<String, Object>> issues = new ArrayList<>();
        Map<String, List<ItemResponse>> bySku = new HashMap<>();
        Map<String, List<ItemResponse>> byName = new HashMap<>();
        for (ItemResponse item : items) {
            if (item.getSku() == null || item.getSku().isBlank()) {
                issues.add(catalogIssue(item, "MISSING_SKU", "SKU is missing."));
            } else {
                bySku.computeIfAbsent(item.getSku().trim().toLowerCase(Locale.ROOT), ignored -> new ArrayList<>()).add(item);
            }
            if (item.getName() == null || item.getName().isBlank()) {
                issues.add(catalogIssue(item, "MISSING_NAME", "Item name is missing."));
            } else {
                byName.computeIfAbsent(normalize(item.getName()), ignored -> new ArrayList<>()).add(item);
            }
            if (item.getPrice() == null || item.getPrice().signum() <= 0) {
                issues.add(catalogIssue(item, "INVALID_PRICE", "Price must be greater than zero."));
            }
            if (item.getGstRate() == null || !VALID_GST_RATES.contains(item.getGstRate())) {
                issues.add(catalogIssue(item, "CHECK_GST", "GST rate is outside the configured common rates; verify it."));
            }
        }
        bySku.values().stream().filter(group -> group.size() > 1).forEach(group ->
                group.forEach(item -> issues.add(catalogIssue(item, "DUPLICATE_SKU", "SKU is shared by multiple catalog items."))));
        byName.values().stream().filter(group -> group.size() > 1).forEach(group ->
                group.forEach(item -> issues.add(catalogIssue(item, "DUPLICATE_NAME", "Another item has the same normalized name."))));

        List<Map<String, Object>> semanticDuplicates = new ArrayList<>();
        try {
            List<Map<String, Object>> compact = items.stream().limit(100)
                    .map(item -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("itemId", item.getItemId());
                        row.put("name", safe(item.getName()));
                        row.put("sku", safe(item.getSku()));
                        row.put("category", safe(item.getCategoryName()));
                        row.put("price", item.getPrice() == null ? BigDecimal.ZERO : item.getPrice());
                        return row;
                    })
                    .toList();
            String prompt = """
                    Find only likely duplicate products or obvious catalog inconsistencies in this retail catalog.
                    Return JSON: {"possibleDuplicates":[{"itemIds":["id1","id2"],"reason":"short reason"}],
                    "reviewItems":[{"itemId":"id","reason":"short reason"}]}. Do not suggest changes to tax law or invent product facts.
                    Catalog: %s
                    """.formatted(objectMapper.writeValueAsString(compact));
            JsonNode root = objectMapper.readTree(geminiService.generateJson(prompt));
            Set<String> validIds = new HashSet<>();
            items.forEach(item -> validIds.add(item.getItemId()));
            JsonNode duplicates = root.path("possibleDuplicates");
            if (duplicates.isArray()) {
                for (JsonNode duplicate : duplicates) {
                    List<String> ids = new ArrayList<>();
                    duplicate.path("itemIds").forEach(node -> {
                        String id = node.asText();
                        if (validIds.contains(id)) ids.add(id);
                    });
                    if (ids.size() >= 2) {
                        semanticDuplicates.add(Map.of("itemIds", ids, "reason", duplicate.path("reason").asText("Review possible duplicate products")));
                    }
                }
            }
            JsonNode reviewItems = root.path("reviewItems");
            if (reviewItems.isArray()) {
                for (JsonNode review : reviewItems) {
                    String id = review.path("itemId").asText();
                    if (validIds.contains(id)) {
                        semanticDuplicates.add(Map.of("itemIds", List.of(id), "reason", review.path("reason").asText("Review item details")));
                    }
                }
            }
        } catch (Exception ignored) {
            // Deterministic checks remain available if the AI audit is unavailable.
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("catalogItemCount", items.size());
        result.put("issues", issues);
        result.put("aiReviewSuggestions", semanticDuplicates);
        result.put("source", semanticDuplicates.isEmpty() ? "rules-and-ai-if-configured" : "rules-and-gemini");
        result.put("requiresHumanReview", true);
        return result;
    }

    public Map<String, Object> parseVoiceCart(VoiceCartRequest request) {
        if (request == null || request.getTranscript() == null || request.getTranscript().isBlank()) {
            throw new BusinessException("Say or enter an item and quantity first");
        }
        List<ItemResponse> catalog = itemService.fetchItems();
        String transcript = request.getTranscript().trim();
        List<Map<String, Object>> parsedLines = matchVoiceTranscript(catalog, transcript);
        String source = parsedLines.isEmpty() ? "gemini" : "catalog-match";
        if (parsedLines.isEmpty()) {
            try {
                String catalogJson = objectMapper.writeValueAsString(catalog.stream()
                        .map(item -> Map.of("itemId", item.getItemId(), "name", safe(item.getName()), "sku", safe(item.getSku())))
                        .toList());
                String prompt = """
                        Convert this cashier speech into cart lines. Use only products from the catalog.
                        Return JSON array [{"itemName":"catalog name","quantity":1}]. If no catalog product matches, return [].
                        Preserve quantities exactly. Transcript: %s
                        Catalog: %s
                        """.formatted(transcript, catalogJson);
                JsonNode rows = objectMapper.readTree(geminiService.generateJson(prompt));
                if (rows.isArray()) {
                    for (JsonNode row : rows) {
                        String requestedName = row.path("itemName").asText("").trim();
                        int quantity = Math.max(1, Math.min(100, row.path("quantity").asInt(1)));
                        ItemResponse item = matchCatalogItem(catalog, "", requestedName);
                        if (item != null) parsedLines.add(voiceLine(item, quantity));
                        else if (!requestedName.isBlank()) parsedLines.add(Map.of("itemName", requestedName, "quantity", quantity, "itemId", "", "matchStatus", "REVIEW"));
                    }
                }
                if (parsedLines.isEmpty()) {
                    parsedLines = matchVoiceTranscript(catalog, transcript);
                    if (!parsedLines.isEmpty()) source = "catalog-match-fallback";
                }
            } catch (Exception ignored) {
                source = "catalog-match-fallback";
                parsedLines = matchVoiceTranscript(catalog, transcript);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("transcript", transcript);
        result.put("lines", parsedLines);
        result.put("source", source);
        result.put("requiresConfirmation", true);
        return result;
    }

    private List<Map<String, Object>> matchVoiceTranscript(List<ItemResponse> catalog, String transcript) {
        List<Map<String, Object>> matches = new ArrayList<>();
        String[] segments = normalize(transcript).split("\\b(?:and|then|also|plus)\\b|[,;]");
        for (String segment : segments) {
            String phrase = segment
                    .replaceAll("\\b(?:add|put|place|buy|get|need|want|please|in|to|the|a|an|cart|of|item|items|product|products|category|categories|qty|quantity|one|two|three|four|five|six|seven|eight|nine|ten)\\b", " ")
                    .replaceAll("\\b\\d+\\b", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            if (phrase.isBlank()) continue;

            ItemResponse best = null;
            int bestScore = 0;
            boolean tied = false;
            for (ItemResponse item : catalog) {
                String name = normalize(item.getName());
                String sku = normalize(item.getSku());
                int score = 0;
                if (phrase.equals(name)) score = 1000;
                else if (!sku.isBlank() && phrase.equals(sku)) score = 950;
                else if (!name.isBlank() && name.contains(phrase)) score = 700 + phrase.length();
                else if (!sku.isBlank() && sku.contains(phrase)) score = 600 + phrase.length();
                else if (!name.isBlank() && phrase.contains(name)) score = 500 + name.length();

                if (score > bestScore) {
                    best = item;
                    bestScore = score;
                    tied = false;
                } else if (score > 0 && score == bestScore) {
                    tied = true;
                }
            }

            if (best != null && !tied) {
                matches.add(voiceLine(best, extractQuantity(segment)));
            }
        }
        return matches;
    }

    private ItemResponse matchCatalogItem(List<ItemResponse> catalog, String sku, String itemName) {
        if (!sku.isBlank()) {
            for (ItemResponse item : catalog) {
                if (item.getSku() != null && item.getSku().equalsIgnoreCase(sku)) return item;
            }
        }
        String normalized = normalize(itemName);
        if (normalized.isBlank()) return null;
        for (ItemResponse item : catalog) {
            if (normalize(item.getName()).equals(normalized)) return item;
        }
        return null;
    }

    private Map<String, Object> voiceLine(ItemResponse item, int quantity) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("itemId", item.getItemId());
        line.put("itemName", item.getName());
        line.put("quantity", quantity);
        line.put("stockQuantity", item.getStockQuantity());
        line.put("matchStatus", "MATCHED");
        return line;
    }

    private int extractQuantity(String transcript) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\b(\\d{1,3})\\b").matcher(transcript);
        if (matcher.find()) return Math.max(1, Math.min(100, Integer.parseInt(matcher.group(1))));
        java.util.regex.Matcher wordMatcher = java.util.regex.Pattern.compile("\\b(one|two|three|four|five|six|seven|eight|nine|ten)\\b").matcher(normalize(transcript));
        if (wordMatcher.find()) {
            return switch (wordMatcher.group(1)) {
                case "two" -> 2;
                case "three" -> 3;
                case "four" -> 4;
                case "five" -> 5;
                case "six" -> 6;
                case "seven" -> 7;
                case "eight" -> 8;
                case "nine" -> 9;
                case "ten" -> 10;
                default -> 1;
            };
        }
        return 1;
    }

    private Map<String, Object> anomaly(String type, String title, String detail, String itemId, String severity) {
        return Map.of("type", type, "title", title, "detail", detail, "itemId", itemId, "severity", severity);
    }

    private Map<String, Object> catalogIssue(ItemResponse item, String code, String detail) {
        return Map.of("itemId", safe(item.getItemId()), "itemName", safe(item.getName()), "sku", safe(item.getSku()), "code", code, "detail", detail);
    }

    private String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim().replaceAll("\\s+", " ");
    }

    private String safe(String value) { return value == null ? "" : value; }

    private double roundMoney(double value) { return Math.round(value * 100.0) / 100.0; }
}
