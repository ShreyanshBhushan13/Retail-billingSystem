package in.smitapriya.billingsoftware.io;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class PurchasePlanRequest {
    private BigDecimal budget;
    private Integer leadTimeDays;
    private String language;
}
