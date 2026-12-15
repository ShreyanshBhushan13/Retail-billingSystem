package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class ForecastService {

    private final OrderEntityRepository orderEntityRepository;
    private final ItemRepository itemRepository;
    private final GeminiService geminiService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final Map<String, CachedForecast> forecastCache = new ConcurrentHashMap<>();

    private record CachedForecast(Map<String, Object> data, String catalogSignature, long expiresAtMs) {}

    public Map<String, Object> generateDemandForecastAndMarketInsights() {
        return generateDemandForecastAndMarketInsights(false, "English");
    }

    public Map<String, Object> generateDemandForecastAndMarketInsights(boolean forceRefresh) {
        return generateDemandForecastAndMarketInsights(forceRefresh, "English");
    }

    public Map<String, Object> generateDemandForecastAndMarketInsights(boolean forceRefresh, String language) {
        String storeId = in.hisabkitab.billingsoftware.Config.StoreContext.getStoreId();
        String targetLang = (language == null || language.isBlank()) ? "English" : language.trim();
        String cacheKey = storeId + ":" + targetLang.toLowerCase(Locale.ENGLISH);
        // Forecast only items currently available in the active catalog. Archived items stay
        // out of owner-facing demand and replenishment recommendations.
        List<ItemEntity> catalogItems = itemRepository.findActiveItemsByStoreId(storeId);
        String catalogSignature = buildCatalogSignature(catalogItems);
        long now = System.currentTimeMillis();
        CachedForecast hit = forecastCache.get(cacheKey);
        if (!forceRefresh && hit != null && now < hit.expiresAtMs()
                && Objects.equals(hit.catalogSignature(), catalogSignature)) {
            return hit.data();
        }
        LocalDate today = LocalDate.now();
        LocalDate historyStart = today.minusDays(89);
        LocalDateTime historyStartTime = historyStart.atStartOfDay();
        List<OrderEntity> completedOrders = orderEntityRepository
                .findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(storeId, historyStartTime)
                .stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .toList();

        // Track units sold in recent window (last 7 days) vs prior window (days 8..21)
        LocalDate recentStart = today.minusDays(6);
        LocalDate priorStart = today.minusDays(20);

        Map<String, Integer> recentUnits = new HashMap<>();
        Map<String, Integer> priorUnits = new HashMap<>();
        Map<String, Double> totalRevenue30d = new HashMap<>();
        Map<String, double[]> dailyUnits = new HashMap<>();
        double[] dailyRevenue = new double[90];
        Set<LocalDate> activeSalesDays = new HashSet<>();

        // Market basket co-occurrence counts
        Map<String, Integer> pairCounts = new HashMap<>();
        Map<String, String> pairLabels = new HashMap<>();

        for (OrderEntity order : completedOrders) {
            LocalDate orderDate = order.getCreatedAt().toLocalDate();
            List<OrderItemEntity> orderItems = order.getItems();
            activeSalesDays.add(orderDate);
            int orderDayIdx = (int) ChronoUnit.DAYS.between(historyStart, orderDate);
            if (orderDayIdx >= 0 && orderDayIdx < 90 && order.getGrandTotal() != null) {
                dailyRevenue[orderDayIdx] += order.getGrandTotal();
            }

            for (OrderItemEntity oi : orderItems) {
                String key = oi.getItemId() != null ? oi.getItemId() : oi.getName();
                int qty = oi.getQuantity() != null ? oi.getQuantity() : 0;
                double rev = (oi.getPrice() != null ? oi.getPrice() : 0.0) * qty;
                if (!orderDate.isBefore(today.minusDays(29))) {
                    totalRevenue30d.merge(key, rev, Double::sum);
                }

                int dayIndex = (int) ChronoUnit.DAYS.between(historyStart, orderDate);
                if (dayIndex >= 0 && dayIndex < 90) {
                    dailyUnits.computeIfAbsent(key, ignored -> new double[90])[dayIndex] += qty;
                }

                if (!orderDate.isBefore(recentStart)) {
                    recentUnits.merge(key, qty, Integer::sum);
                } else if (!orderDate.isBefore(priorStart)) {
                    priorUnits.merge(key, qty, Integer::sum);
                }
            }

            // Co-occurring pairs for Market Basket
            for (int i = 0; i < orderItems.size(); i++) {
                for (int j = i + 1; j < orderItems.size(); j++) {
                    String nameA = orderItems.get(i).getName();
                    String nameB = orderItems.get(j).getName();
                    if (nameA == null || nameB == null || nameA.equals(nameB)) continue;
                    String pairKey = nameA.compareTo(nameB) < 0 ? nameA + "||" + nameB : nameB + "||" + nameA;
                    pairCounts.merge(pairKey, 1, Integer::sum);
                    pairLabels.putIfAbsent(pairKey, nameA.compareTo(nameB) < 0 ? nameA + " + " + nameB : nameB + " + " + nameA);
                }
            }
        }

        List<Map<String, Object>> itemForecasts = new ArrayList<>();
        double evaluationActualUnits = 0.0;
        double evaluationAbsError = 0.0;
        int evaluationProducts = 0;
        long historySpanDays = completedOrders.isEmpty() ? 0
                : ChronoUnit.DAYS.between(completedOrders.stream()
                        .map(order -> order.getCreatedAt().toLocalDate())
                        .min(LocalDate::compareTo).orElse(today), today) + 1;

        for (ItemEntity item : catalogItems) {
            String key = item.getItemId();
            int rec7 = recentUnits.getOrDefault(key, 0);
            int pri14 = priorUnits.getOrDefault(key, 0);

            double recentDaily = rec7 / 7.0;
            double priorDaily = pri14 / 14.0;
            double[] history = dailyUnits.getOrDefault(key, new double[90]);
            ForecastModel selectedModel = selectModel(history);
            double forecastDaily = selectedModel.dailyRate(history, history.length);
            BacktestResult backtest = evaluateModel(selectedModel, history);
            if (backtest.actualUnits() > 0) {
                evaluationProducts++;
                evaluationActualUnits += backtest.actualUnits();
            }
            evaluationAbsError += backtest.absoluteError();

            int predictedNext7d = (int) Math.max(0, Math.round(forecastDaily * 7.0));
            int predictedNext30d = (int) Math.max(0, Math.round(forecastDaily * 30.0));
            int stock = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
            int threshold = item.getLowStockThreshold() != null ? item.getLowStockThreshold() : 5;

            double daysLeft = forecastDaily > 0.01 ? roundOne(stock / forecastDaily) : (stock > 0 ? 99.0 : 0.0);
            int suggestedReorder = Math.max(0, (predictedNext7d * 2 + threshold) - stock);

            String trend;
            if (recentDaily > priorDaily * 1.15 && rec7 > 0) {
                trend = "RISING";
            } else if (priorDaily > recentDaily * 1.25 && pri14 > 0) {
                trend = "DECLINING";
            } else {
                trend = "STEADY";
            }

            String whyReason;
            if (stock <= 0 && predictedNext7d > 0) {
                whyReason = "Out of stock with active demand — reorder +" + suggestedReorder + " units";
            } else if ("RISING".equals(trend)) {
                whyReason = "Rising velocity (" + rec7 + " sold last 7d)" + (daysLeft <= 7 ? ", low cover" : "");
            } else if (daysLeft <= 7) {
                whyReason = "Low stock cover (" + (int) Math.ceil(daysLeft) + "d left) at current run rate";
            } else if (predictedNext7d > 0) {
                whyReason = "Steady order rate (~" + predictedNext7d + "/wk), healthy stock";
            } else {
                whyReason = "No recent orders; stock at " + stock + " units";
            }

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("itemId", item.getItemId());
            row.put("name", item.getName());
            row.put("sku", item.getSku());
            row.put("categoryName", item.getCategory() != null ? item.getCategory().getName() : "");
            row.put("currentStock", stock);
            row.put("lowStockThreshold", threshold);
            row.put("needsImmediateRecovery", stock <= threshold || suggestedReorder > 0);
            row.put("soldLast7Days", rec7);
            row.put("predictedNext7Days", predictedNext7d);
            row.put("predictedNext30Days", predictedNext30d);
            row.put("daysUntilStockout", daysLeft);
            row.put("suggestedReorderQty", suggestedReorder);
            row.put("trend", trend);
            row.put("whyReason", whyReason);
            row.put("revenue30d", roundTwo(totalRevenue30d.getOrDefault(key, 0.0)));
            Double itemAccuracy = null;
            if (historySpanDays >= 56 && backtest.historySaleDays() >= 4
                    && backtest.firstSaleDay() <= 34 && backtest.actualUnits() >= 5
                    && backtest.saleDays() >= 2) {
                double itemWape = backtest.absoluteError() / backtest.actualUnits();
                itemAccuracy = roundOne(Math.max(0.0, Math.min(100.0, (1.0 - itemWape) * 100.0)));
            }
            row.put("backtestedAccuracyPercent", itemAccuracy);
            row.put("accuracySampleUnits", (int) backtest.actualUnits());
            row.put("accuracySampleSalesDays", backtest.saleDays());
            itemForecasts.add(row);
        }

        // Rank by predicted demand then revenue
        itemForecasts.sort((a, b) -> {
            int cmp = Integer.compare((Integer) b.get("predictedNext7Days"), (Integer) a.get("predictedNext7Days"));
            if (cmp != 0) return cmp;
            return Double.compare((Double) b.get("revenue30d"), (Double) a.get("revenue30d"));
        });

        Double accuracyPercent = null;
        if (historySpanDays >= 56 && activeSalesDays.size() >= 14 && evaluationActualUnits >= 20) {
            double wape = evaluationAbsError / evaluationActualUnits;
            accuracyPercent = roundOne(Math.max(0.0, Math.min(100.0, (1.0 - wape) * 100.0)));
        }

        List<Map<String, Object>> marketBundles = pairCounts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .map(e -> {
                    Map<String, Object> bundle = new LinkedHashMap<>();
                    bundle.put("combo", pairLabels.get(e.getKey()));
                    bundle.put("coOccurrences", e.getValue());
                    bundle.put("confidencePercent",
                            completedOrders.isEmpty() ? 0 : Math.min(100, (int) Math.round((e.getValue() * 100.0) / completedOrders.size())));
                    return bundle;
                })
                .toList();

        Map<String, Object> aiMarketNarrative = generateMarketNarrative(itemForecasts, marketBundles, accuracyPercent, targetLang);
        RevenueForecastBundle revenueBundle = buildRevenueForecastSeries(dailyRevenue, historyStart, today);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("forecastAccuracyPercent", accuracyPercent);
        response.put("accuracySampleProducts", evaluationProducts);
        response.put("accuracySampleUnits", (int) evaluationActualUnits);
        response.put("accuracySampleSalesDays", activeSalesDays.size());
        response.put("accuracyHistoryDays", historySpanDays);
        response.put("accuracyMethod", "21-day rolling holdout WAPE across three weekly windows; requires 56 days of history, 14 sales days, and 20 evaluated units");
        response.put("itemAccuracyMethod", "Per-item 21-day rolling holdout WAPE; requires 56 days of store history, item sales on at least 4 historical days, and at least 5 held-out units across 2 or more days");
        response.put("modelMethod", "Holt's Double Exponential Smoothing + Day-of-Week Seasonality competed against 7/14/28/56-day & recency models");
        response.put("actualVsPredictedSeries", revenueBundle.series());
        response.put("revenueForecastReport", revenueBundle.report());
        response.put("language", targetLang);
        response.put("evaluatedOrders90d", completedOrders.size());
        response.put("evaluatedOrders30d", completedOrders.stream()
                .filter(order -> !order.getCreatedAt().toLocalDate().isBefore(today.minusDays(29)))
                .count());
        response.put("itemForecasts", itemForecasts);
        response.put("marketBundles", marketBundles);
        response.put("marketInsights", aiMarketNarrative);
        response.put("generatedAt", LocalDateTime.now().toString());
        forecastCache.put(cacheKey, new CachedForecast(response, catalogSignature, System.currentTimeMillis() + 300_000L));
        return response;
    }

    private String buildCatalogSignature(List<ItemEntity> catalogItems) {
        return catalogItems.stream()
                .sorted(Comparator.comparing(ItemEntity::getItemId, Comparator.nullsFirst(String::compareTo)))
                .map(i -> i.getItemId() + ":" + (i.getStockQuantity() != null ? i.getStockQuantity() : 0)
                        + ":" + (i.getLowStockThreshold() != null ? i.getLowStockThreshold() : 5)
                        + ":" + (i.getCategory() != null ? i.getCategory().getName() : ""))
                .reduce((a, b) -> a + "|" + b)
                .orElse("");
    }

    private enum ForecastModel {
        LAST_7_DAYS(7),
        LAST_14_DAYS(14),
        LAST_28_DAYS(28),
        LAST_56_DAYS(56),
        RECENCY_WEIGHTED(0),
        HOLT_SEASONAL(0);

        private final int windowDays;

        ForecastModel(int windowDays) {
            this.windowDays = windowDays;
        }

        double dailyRate(double[] demand, int endExclusive) {
            if (this == HOLT_SEASONAL) {
                return holtSeasonalAverageNextDays(demand, endExclusive, 7);
            }
            if (this != RECENCY_WEIGHTED) {
                return averageDailyDemand(demand, endExclusive, windowDays);
            }
            return 0.5 * averageDailyDemand(demand, endExclusive, 7)
                    + 0.3 * averageDailyDemand(demand, endExclusive, 28)
                    + 0.2 * averageDailyDemand(demand, endExclusive, 56);
        }
    }

    private record RevenueForecastBundle(List<Map<String, Object>> series, Map<String, Object> report) {}

    private RevenueForecastBundle buildRevenueForecastSeries(double[] dailyRevenue, LocalDate historyStart, LocalDate today) {
        int totalDays = dailyRevenue.length; // 90 days ending at today (index 89)
        int backtestWindow = 14;
        int startIdx = Math.max(7, totalDays - backtestWindow);

        List<Map<String, Object>> series = new ArrayList<>();
        double sumAbsError = 0.0;
        double sumActual = 0.0;
        double sumPctError = 0.0;
        int nonZeroActualDays = 0;
        int evaluatedDays = 0;

        for (int i = startIdx; i < totalDays; i++) {
            double actual = roundTwo(dailyRevenue[i]);
            double predicted = roundTwo(Math.max(0.0, holtSeasonalPredictDay(dailyRevenue, i, 1)));
            LocalDate date = historyStart.plusDays(i);

            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", date.toString());
            point.put("label", date.getDayOfMonth() + "/" + date.getMonthValue());
            point.put("actualSales", actual);
            point.put("predictedSales", predicted);
            point.put("type", "HISTORY");
            series.add(point);

            if (actual > 0.0 || predicted > 0.0) {
                sumAbsError += Math.abs(actual - predicted);
                sumActual += actual;
                evaluatedDays++;
            }
            if (actual > 0.0) {
                double denom = (actual + predicted) / 2.0;
                sumPctError += denom > 0.0 ? Math.abs(actual - predicted) / denom : 0.0;
                nonZeroActualDays++;
            }
        }

        double next7Total = 0.0;
        for (int h = 1; h <= 7; h++) {
            double predicted = roundTwo(Math.max(0.0, holtSeasonalPredictDay(dailyRevenue, totalDays, h)));
            next7Total += predicted;
            LocalDate futureDate = today.plusDays(h);

            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", futureDate.toString());
            point.put("label", futureDate.getDayOfMonth() + "/" + futureDate.getMonthValue());
            point.put("actualSales", null);
            point.put("predictedSales", predicted);
            point.put("type", "FORECAST");
            series.add(point);
        }

        double mae = evaluatedDays > 0 ? roundTwo(sumAbsError / evaluatedDays) : 0.0;
        Double mape = nonZeroActualDays >= 3 ? roundOne((sumPctError / nonZeroActualDays) * 100.0) : null;
        Double wapeAccuracy = sumActual > 0.0
                ? roundOne(Math.max(0.0, Math.min(100.0, (1.0 - (sumAbsError / sumActual)) * 100.0)))
                : null;

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("modelName", "Holt's Linear Trend + Day-of-Week Seasonality");
        report.put("evaluatedDays", evaluatedDays);
        report.put("actualDaysWithSales", nonZeroActualDays);
        report.put("maeRupees", mae);
        report.put("mapePercent", mape);
        report.put("accuracyPercent", wapeAccuracy);
        report.put("next7DaysPredictedRevenue", roundTwo(next7Total));
        report.put("last14DaysActualRevenue", roundTwo(sumActual));
        return new RevenueForecastBundle(series, report);
    }

    /**
     * Pure-Java Holt's Double Exponential Smoothing with multiplicative day-of-week seasonality.
     */
    static double holtSeasonalPredictDay(double[] series, int trainEndExclusive, int horizonDays) {
        int end = Math.max(0, Math.min(trainEndExclusive, series.length));
        if (end == 0) return 0.0;
        // Do not treat an in-progress today (0 sales so far) as a drop to zero
        if (end == series.length && end > 1 && series[end - 1] == 0.0) {
            end -= 1;
        }

        int firstNonZero = -1;
        for (int i = 0; i < end; i++) {
            if (series[i] > 0.0) {
                firstNonZero = i;
                break;
            }
        }
        if (firstNonZero == -1) return 0.0;

        double recentSum = 0.0;
        int recentStart = Math.max(firstNonZero, end - 14);
        int recentDays = Math.max(1, end - recentStart);
        for (int i = recentStart; i < end; i++) {
            recentSum += series[i];
        }
        double recentMean = recentSum / recentDays;

        // Compute day-of-week seasonal indices (clipped to [0.65, 1.5])
        double[] dowSum = new double[7];
        int[] dowCount = new int[7];
        double overallSum = 0.0;
        int overallCount = 0;
        for (int i = firstNonZero; i < end; i++) {
            int dow = i % 7;
            dowSum[dow] += series[i];
            dowCount[dow]++;
            overallSum += series[i];
            overallCount++;
        }
        double overallMean = overallCount > 0 ? overallSum / overallCount : 0.0;
        double[] seasonal = new double[7];
        for (int d = 0; d < 7; d++) {
            if (overallMean > 0.0 && dowCount[d] >= 2) {
                double raw = (dowSum[d] / dowCount[d]) / overallMean;
                seasonal[d] = Math.max(0.65, Math.min(1.5, raw));
            } else {
                seasonal[d] = 1.0;
            }
        }

        // Holt's linear trend on deseasonalized series with damped negative trend
        double alpha = 0.30;
        double beta = 0.12;
        double level = series[firstNonZero] / seasonal[firstNonZero % 7];
        double trend = 0.0;
        for (int i = firstNonZero + 1; i < end; i++) {
            double deseasonalized = series[i] / seasonal[i % 7];
            double prevLevel = level;
            level = alpha * deseasonalized + (1.0 - alpha) * Math.max(0.0, level + trend);
            trend = beta * (level - prevLevel) + (1.0 - beta) * trend;
            trend = Math.max(-0.08 * level, Math.min(0.15 * level, trend));
        }
        double rawForecast = level + Math.min(7, horizonDays) * 0.35 * trend;
        double floorBase = recentMean * 0.35;
        double dampedForecastBase = Math.max(floorBase, rawForecast);
        int targetDow = (end - 1 + horizonDays) % 7;
        return Math.max(0.0, dampedForecastBase * seasonal[targetDow]);
    }

    static double holtSeasonalAverageNextDays(double[] series, int trainEndExclusive, int horizonDays) {
        if (horizonDays <= 0) return 0.0;
        double sum = 0.0;
        for (int h = 1; h <= horizonDays; h++) {
            sum += holtSeasonalPredictDay(series, trainEndExclusive, h);
        }
        return sum / horizonDays;
    }

    private record BacktestResult(double absoluteError, double actualUnits, int saleDays,
                                  int historySaleDays, int firstSaleDay) {}

    private ForecastModel selectModel(double[] history) {
        List<Integer> selectionWindows = List.of(history.length - 42, history.length - 35, history.length - 28);
        ForecastModel bestModel = ForecastModel.RECENCY_WEIGHTED;
        double bestError = Double.POSITIVE_INFINITY;

        for (ForecastModel model : ForecastModel.values()) {
            double candidateError = 0.0;
            double candidateActual = 0.0;
            for (int windowStart : selectionWindows) {
                double actual = sumDemand(history, windowStart, windowStart + 7);
                double predicted = model.dailyRate(history, windowStart) * 7.0;
                candidateError += Math.abs(actual - predicted);
                candidateActual += actual;
            }
            if (candidateActual > 0 && candidateError < bestError) {
                bestModel = model;
                bestError = candidateError;
            }
        }
        return bestModel;
    }

    private BacktestResult evaluateModel(ForecastModel model, double[] history) {
        double absoluteError = 0.0;
        double actualUnits = 0.0;
        int saleDays = 0;
        int historySaleDays = 0;
        int firstSaleDay = history.length;
        for (int day = 0; day < history.length; day++) {
            if (history[day] > 0) {
                historySaleDays++;
                firstSaleDay = Math.min(firstSaleDay, day);
            }
        }
        for (int windowStart = history.length - 21; windowStart < history.length; windowStart += 7) {
            double actual = sumDemand(history, windowStart, windowStart + 7);
            double predicted = model.dailyRate(history, windowStart) * 7.0;
            absoluteError += Math.abs(actual - predicted);
            actualUnits += actual;
            for (int day = windowStart; day < windowStart + 7; day++) {
                if (history[day] > 0) saleDays++;
            }
        }
        return new BacktestResult(absoluteError, actualUnits, saleDays, historySaleDays, firstSaleDay);
    }

    private static double averageDailyDemand(double[] demand, int endExclusive, int windowDays) {
        int end = Math.max(0, Math.min(endExclusive, demand.length));
        int start = Math.max(0, end - windowDays);
        int days = end - start;
        return days == 0 ? 0.0 : sumDemand(demand, start, end) / days;
    }

    private static double sumDemand(double[] demand, int startInclusive, int endExclusive) {
        int start = Math.max(0, Math.min(startInclusive, demand.length));
        int end = Math.max(start, Math.min(endExclusive, demand.length));
        double total = 0.0;
        for (int i = start; i < end; i++) {
            total += demand[i];
        }
        return total;
    }

    private Map<String, Object> generateMarketNarrative(
            List<Map<String, Object>> forecasts,
            List<Map<String, Object>> bundles,
            Double accuracyPercent,
            String language) {
        try {
            Map<String, Object> compact = Map.of(
                    "forecastAccuracyPercent", accuracyPercent == null ? "not available" : accuracyPercent,
                    "topForecastItems", forecasts.stream().limit(6).toList(),
                    "frequentCombos", bundles
            );
            String prompt = """
                    You are a specialized retail demand forecaster. Keep every answer ULTRA-BRIEF and direct (NO paragraphs).
                    Write values in %s language (keep JSON keys in English).
                    Return ONLY a JSON object with this schema:
                    {
                      "nextHotItems": ["Product Name — concise 1-point reason under 10 words (top 3 items)"],
                      "pricingAndStockAction": "1 crisp action under 12 words in %s"
                    }

                    Forecast Data:
                    """.formatted(language, language) + objectMapper.writeValueAsString(compact);

            String json = geminiService.generateJson(prompt);
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            parsed.put("source", "gemini-ai");
            return parsed;
        } catch (Exception ex) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            List<String> topNames = forecasts.stream()
                    .limit(3)
                    .map(f -> f.get("name") + " — " + f.get("whyReason"))
                    .toList();
            fallback.put("nextHotItems", topNames.isEmpty() ? List.of("No order velocity yet") : topNames);
            fallback.put("pricingAndStockAction", "Restock items with 0–7 days stock cover first.");
            fallback.put("source", "statistical-fallback");
            return fallback;
        }
    }

    private double roundOne(double val) {
        return Math.round(val * 10.0) / 10.0;
    }

    private double roundTwo(double val) {
        return Math.round(val * 100.0) / 100.0;
    }
}
