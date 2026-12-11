package in.hisabkitab.billingsoftware.io;

import lombok.*;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ItemRequest {
    private String name;
    private BigDecimal price;
    private BigDecimal purchaseCost;
    private String categoryId;
    private String description;
    private String sku;
    private Boolean skuSuggestedByAi;
    private Integer stockQuantity;
    private Integer lowStockThreshold;
    private Double gstRate;
}
