package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class OrderRequest {
    private String customerName;
    private String phoneNumber;
    private String customerEmail;
    private String clientOrderRef;
    private List<OrderItemRequest> cartItems;
    private Double subtotal;
    private Double tax;
    private Double grandTotal;
    private String paymentMethod;
    private String promoCode;
    private Integer loyaltyPointsToRedeem;
    private Double cashAmount;
    private Double upiAmount;
    private Double cashTendered;
    private Boolean applyRoundOff;

    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class OrderItemRequest {
        private String itemId;
        private String name;
        private Double price;
        private Integer quantity;
        private Double customUnitPrice;
        private Double lineDiscountAmount;
        private Boolean soldInPack;
    }
}
