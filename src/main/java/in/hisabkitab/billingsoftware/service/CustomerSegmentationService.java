package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CustomerSegmentationService {

    private final OrderEntityRepository orderEntityRepository;

    private static class RawRfm {
        String key;
        String name;
        String phone;
        LocalDate lastOrderDate;
        int frequency;
        double monetary;
    }

    public record RfmCustomerPoint(
            String name,
            String phone,
            long recencyDays,
            int frequency,
            double monetary,
            String segment,
            String recommendedAction
    ) {}

    @Transactional(readOnly = true)
    public Map<String, Object> segmentStoreCustomers() {
        String storeId = StoreContext.getStoreId();
        LocalDate today = LocalDate.now();
        List<OrderEntity> orders = orderEntityRepository
                .findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(storeId, today.minusDays(365).atStartOfDay())
                .stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .toList();

        Map<String, RawRfm> grouped = new LinkedHashMap<>();
        for (OrderEntity order : orders) {
            String phone = order.getPhoneNumber() != null ? order.getPhoneNumber().trim() : "";
            String name = order.getCustomerName() != null ? order.getCustomerName().trim() : "";
            if (phone.isEmpty() && (name.isEmpty() || "walk-in customer".equalsIgnoreCase(name))) {
                continue;
            }
            String key = !phone.isEmpty() ? phone : "NAME:" + name.toLowerCase(Locale.ENGLISH);
            LocalDate orderDate = order.getCreatedAt().toLocalDate();
            RawRfm entry = grouped.computeIfAbsent(key, ignored -> {
                RawRfm r = new RawRfm();
                r.key = key;
                r.name = !name.isEmpty() ? name : "Customer";
                r.phone = phone;
                r.lastOrderDate = orderDate;
                return r;
            });
            if (orderDate.isAfter(entry.lastOrderDate)) {
                entry.lastOrderDate = orderDate;
            }
            if ((entry.name == null || entry.name.equals("Customer")) && !name.isEmpty()) {
                entry.name = name;
            }
            entry.frequency += 1;
            entry.monetary += order.getGrandTotal() != null ? order.getGrandTotal() : 0.0;
        }

        List<RawRfm> rawList = new ArrayList<>(grouped.values());
        List<RfmCustomerPoint> segmented = clusterRfmCustomers(rawList, today);

        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String seg : List.of("Champions", "Loyal", "Potential", "At-Risk")) {
            counts.put(seg, 0);
        }
        Map<String, Double> revenueBySeg = new LinkedHashMap<>();
        for (RfmCustomerPoint p : segmented) {
            counts.merge(p.segment(), 1, Integer::sum);
            revenueBySeg.merge(p.segment(), p.monetary(), Double::sum);
        }

        List<Map<String, Object>> segmentSummary = new ArrayList<>();
        for (String seg : List.of("Champions", "Loyal", "Potential", "At-Risk")) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("segment", seg);
            s.put("count", counts.getOrDefault(seg, 0));
            s.put("totalSpend", roundTwo(revenueBySeg.getOrDefault(seg, 0.0)));
            s.put("action", actionForSegment(seg));
            segmentSummary.add(s);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalCustomers", segmented.size());
        result.put("method", segmented.size() >= 4 ? "RFM + K-Means Clustering (k=" + Math.min(4, segmented.size()) + ")" : "RFM Rule-Based (< 4 customers)");
        result.put("segmentSummary", segmentSummary);
        result.put("customers", segmented.stream().limit(30).toList());
        return result;
    }

    static List<RfmCustomerPoint> clusterRfmCustomers(List<RawRfm> rawList, LocalDate today) {
        if (rawList.isEmpty()) {
            return List.of();
        }
        int n = rawList.size();
        long[] recency = new long[n];
        double[][] features = new double[n][3];
        for (int i = 0; i < n; i++) {
            RawRfm r = rawList.get(i);
            recency[i] = Math.max(0, ChronoUnit.DAYS.between(r.lastOrderDate, today));
            features[i][0] = 1.0 / (1.0 + recency[i]); // higher = more recent
            features[i][1] = r.frequency;
            features[i][2] = r.monetary;
        }

        if (n < 4) {
            List<RfmCustomerPoint> out = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                RawRfm r = rawList.get(i);
                String seg = ruleSegment(recency[i], r.frequency, r.monetary);
                out.add(new RfmCustomerPoint(r.name, r.phone, recency[i], r.frequency, roundTwo(r.monetary), seg, actionForSegment(seg)));
            }
            out.sort(Comparator.comparingDouble(RfmCustomerPoint::monetary).reversed());
            return out;
        }

        // Min-max normalize features into [0, 1]
        double[][] norm = new double[n][3];
        for (int col = 0; col < 3; col++) {
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < n; i++) {
                min = Math.min(min, features[i][col]);
                max = Math.max(max, features[i][col]);
            }
            double span = max - min;
            for (int i = 0; i < n; i++) {
                norm[i][col] = span > 1e-9 ? (features[i][col] - min) / span : 0.5;
            }
        }

        int k = Math.min(4, n);
        // Deterministic quantile initialization ordered by composite RFM score
        Integer[] orderIdx = new Integer[n];
        for (int i = 0; i < n; i++) orderIdx[i] = i;
        Arrays.sort(orderIdx, Comparator.comparingDouble(idx ->
                norm[idx][0] + norm[idx][1] + norm[idx][2]));

        double[][] centroids = new double[k][3];
        for (int c = 0; c < k; c++) {
            int seedIdx = orderIdx[(int) Math.floor((c * (n - 1.0)) / Math.max(1, k - 1))];
            centroids[c] = Arrays.copyOf(norm[seedIdx], 3);
        }

        int[] assignments = new int[n];
        Arrays.fill(assignments, -1);

        for (int iter = 0; iter < 25; iter++) {
            boolean changed = false;
            for (int i = 0; i < n; i++) {
                int bestCluster = 0;
                double bestDist = Double.POSITIVE_INFINITY;
                for (int c = 0; c < k; c++) {
                    double dist = sqDist(norm[i], centroids[c]);
                    if (dist < bestDist) {
                        bestDist = dist;
                        bestCluster = c;
                    }
                }
                if (assignments[i] != bestCluster) {
                    assignments[i] = bestCluster;
                    changed = true;
                }
            }
            if (!changed && iter > 0) break;

            double[][] sums = new double[k][3];
            int[] counts = new int[k];
            for (int i = 0; i < n; i++) {
                int c = assignments[i];
                counts[c]++;
                for (int col = 0; col < 3; col++) {
                    sums[c][col] += norm[i][col];
                }
            }
            for (int c = 0; c < k; c++) {
                if (counts[c] > 0) {
                    for (int col = 0; col < 3; col++) {
                        centroids[c][col] = sums[c][col] / counts[c];
                    }
                }
            }
        }

        // Rank clusters by centroid RFM score (highest = Champions, lowest = At-Risk)
        Integer[] clusterOrder = new Integer[k];
        for (int c = 0; c < k; c++) clusterOrder[c] = c;
        Arrays.sort(clusterOrder, Comparator.comparingDouble((Integer c) ->
                0.35 * centroids[c][0] + 0.35 * centroids[c][1] + 0.30 * centroids[c][2]).reversed());

        String[] labels = {"Champions", "Loyal", "Potential", "At-Risk"};
        Map<Integer, String> clusterLabel = new HashMap<>();
        for (int rank = 0; rank < k; rank++) {
            clusterLabel.put(clusterOrder[rank], labels[Math.min(rank, labels.length - 1)]);
        }

        List<RfmCustomerPoint> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            RawRfm r = rawList.get(i);
            String seg = clusterLabel.getOrDefault(assignments[i], "Potential");
            out.add(new RfmCustomerPoint(r.name, r.phone, recency[i], r.frequency, roundTwo(r.monetary), seg, actionForSegment(seg)));
        }
        out.sort(Comparator.comparingDouble(RfmCustomerPoint::monetary).reversed());
        return out;
    }

    private static String ruleSegment(long recencyDays, int frequency, double monetary) {
        if (frequency >= 3 && recencyDays <= 30) return "Champions";
        if (frequency >= 2 && recencyDays <= 60) return "Loyal";
        if (recencyDays > 45) return "At-Risk";
        return "Potential";
    }

    private static String actionForSegment(String segment) {
        return switch (segment) {
            case "Champions" -> "Reward with VIP loyalty bonus or early offers";
            case "Loyal" -> "Offer combo bundles to grow basket size";
            case "Potential" -> "Send second-visit coupon to build habit";
            default -> "Send win-back discount promo via SMS/Email";
        };
    }

    private static double sqDist(double[] a, double[] b) {
        double d0 = a[0] - b[0];
        double d1 = a[1] - b[1];
        double d2 = a[2] - b[2];
        return d0 * d0 + d1 * d1 + d2 * d2;
    }

    private static double roundTwo(double val) {
        return Math.round(val * 100.0) / 100.0;
    }
}
