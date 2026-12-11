package in.hisabkitab.billingsoftware.io;

import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

@Data
public class PurchaseOrderRequest {
    private String supplierName;
    private List<Line> lines;

    @Data
    public static class Line {
        private String itemId;
        private Integer quantity;
        private BigDecimal unitCost;
    }
}
