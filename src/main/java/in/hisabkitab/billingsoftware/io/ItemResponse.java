package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.sql.Timestamp;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ItemResponse {
    private String itemId;
    private String name;
    private BigDecimal price;
    private BigDecimal purchaseCost;
    private String categoryId;
    private String description;
    private String categoryName;
    private String imgUrl;
    private String sku;
    private Integer stockQuantity;
    private Integer lowStockThreshold;
    private Double gstRate;
    private Boolean lowStock;
    private Timestamp createdAt;
    private Timestamp updatedAt;
}
