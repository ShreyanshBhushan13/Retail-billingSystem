package in.hisabkitab.billingsoftware.io;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class StockReceiptLine {
    private String itemId;
    private Integer quantity;
    private BigDecimal unitCost;
}
