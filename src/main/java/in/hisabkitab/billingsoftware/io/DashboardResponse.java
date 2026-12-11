package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Builder
public class DashboardResponse {
    private Double todaySales;
    private Long todayOrderCount;
    private Integer todayUnitsSold;
    private Integer totalActiveItems;
    private Double monthSales;
    private Long monthOrderCount;
    private Double yearSales;
    private Long yearOrderCount;
    private Double totalRevenue;
    private Long totalCompletedOrders;
    private Double averageOrderValue;
    private Double cashEarnedTotal;
    private Double upiEarnedTotal;
    private Integer lowStockCount;
    private List<OrderResponse> recentOrders;
    private List<ItemResponse> lowStockItems;
    private List<DailySalesPoint> salesLast7Days;
    private Integer selectedYear;
    private List<Integer> availableYears;
    private List<PeriodSalesPoint> monthlySales;
    private List<PeriodSalesPoint> yearlySales;
    private Map<String, Double> paymentBreakdown;
    private List<TopItemStat> topSellingItems;

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    public static class DailySalesPoint {
        private String date;
        private Double revenue;
        private Long orderCount;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    public static class PeriodSalesPoint {
        private String periodKey;
        private String label;
        private Double revenue;
        private Long orderCount;
    }

    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    @Builder
    public static class TopItemStat {
        private String itemId;
        private String name;
        private Integer quantitySold;
        private Double revenue;
    }
}
