package in.hisabkitab.billingsoftware.io;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class StockReceiptLine {
    private String itemId;
    private Integer quantity;
    private BigDecimal unitCost;
    private String batchNumber;
    private LocalDate expiryDate;
}
