package in.hisabkitab.billingsoftware.io;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class InventoryReportResponse {
    private int periodDays;
    private List<CategorySales> categorySales;
    private List<ProductMovement> fastMoving;
    private List<ProductMovement> slowMoving;
    private List<ProductMovement> deadStock;

    @Data @Builder
    public static class CategorySales {
        private String categoryId;
        private String categoryName;
        private int unitsSold;
        private double revenue;
    }

    @Data @Builder
    public static class ProductMovement {
        private String itemId;
        private String itemName;
        private String sku;
        private String categoryName;
        private int unitsSold;
        private int currentStock;
        private double revenue;
        private String lastSoldAt;
    }
}
