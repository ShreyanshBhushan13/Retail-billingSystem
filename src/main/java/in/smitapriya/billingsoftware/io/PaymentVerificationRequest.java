package in.smitapriya.billingsoftware.io;

import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PaymentVerificationRequest {
    @JsonAlias({"razorpay_order_id", "razorpayOrderId"})
    private String razorPayOrderId;

    @JsonAlias({"razorpay_payment_id"})
    private String razorpayPaymentId;

    @JsonAlias({"razorpay_signature"})
    private String razorpaySignature;

    private String orderId;
}
