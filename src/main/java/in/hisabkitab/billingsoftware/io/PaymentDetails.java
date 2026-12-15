package in.hisabkitab.billingsoftware.io;

import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Embeddable
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentDetails {
    private String razorpayOrderId;
    private String razorpayPaymentId;
    private String razorpaySignature;
    @jakarta.persistence.Column(name = "manual_payment_reference", length = 120)
    private String manualPaymentReference;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private Double cashAmount;
    private Double upiAmount;
    private Double cashTendered;
    private Double changeReturned;
    private String refundReason;
    private LocalDateTime refundedAt;

    public enum PaymentStatus {
        PENDING, COMPLETED, FAILED, REFUNDED
    }
}
