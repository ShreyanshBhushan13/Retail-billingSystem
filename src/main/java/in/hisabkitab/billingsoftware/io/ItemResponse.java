package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;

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
    private String hsnCode;
    private String batchNumber;
    private LocalDate expiryDate;
    private Long daysToExpiry;
    private String expiryStatus;
    private String baseUnit;
    private String packUnit;
    private Integer unitsPerPack;
    private Integer stockQuantity;
    private Integer lowStockThreshold;
    private Double gstRate;
    private Boolean lowStock;
    private Timestamp createdAt;
    private Timestamp updatedAt;
}
