package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Builder
public class OrderResponse {
    private String orderId;
    private String customerName;
    private String phoneNumber;
    private String customerEmail;
    private List<OrderResponse.OrderItemResponse> items;
    private Double subtotal;
    private Double discountAmount;
    private Double tax;
    private Double roundOffAmount;
    private Double grandTotal;
    private String promoCode;
    private Integer loyaltyPointsRedeemed;
    private Integer loyaltyPointsEarned;
    private String cashierEmail;
    private String cashierName;
    private PaymentMethod paymentMethod;
    private LocalDateTime createdAt;
    private PaymentDetails paymentDetails;

    @NoArgsConstructor
    @AllArgsConstructor
    @Data
    @Builder
    public static class OrderItemResponse {
        private String itemId;
        private String name;
        private String hsnCode;
        private Double price;
        private Double lineDiscountAmount;
        private Integer quantity;
        private Double gstRate;
        private Double taxAmount;
        private String unitLabel;
        private Integer packMultiplier;
    }
}
