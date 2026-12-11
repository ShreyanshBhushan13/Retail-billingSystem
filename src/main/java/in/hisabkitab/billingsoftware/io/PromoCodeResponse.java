package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PromoCodeResponse {
    private Long id;
    private String code;
    private String discountType;
    private Double discountValue;
    private Double minOrderAmount;
    private Double maxDiscountAmount;
    private LocalDate expiryDate;
    private Boolean active;
    private Integer usageCount;
    private Double calculatedDiscount;
}
