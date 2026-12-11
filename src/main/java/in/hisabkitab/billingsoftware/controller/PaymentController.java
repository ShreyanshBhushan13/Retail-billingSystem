package in.hisabkitab.billingsoftware.controller;

import com.razorpay.RazorpayException;
import in.hisabkitab.billingsoftware.io.OrderResponse;
import in.hisabkitab.billingsoftware.io.PaymentRequest;
import in.hisabkitab.billingsoftware.io.PaymentVerificationRequest;
import in.hisabkitab.billingsoftware.io.RazorpayOrderResponse;
import in.hisabkitab.billingsoftware.service.OrderService;
import in.hisabkitab.billingsoftware.service.RazorpayService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {
    private final RazorpayService razorpayService;
    private final OrderService orderService;

    @PostMapping("/create-order")
    @ResponseStatus(HttpStatus.CREATED)
    public RazorpayOrderResponse createRazorpayOrder(@RequestBody PaymentRequest request) throws RazorpayException {
        return razorpayService.createOrder(request.getAmount(), request.getCurrency());
    }

    @PostMapping("/verify")
    public OrderResponse verifyPayment(@RequestBody PaymentVerificationRequest request) {
        return orderService.verifyPayment(request);
    }

    @PostMapping("/webhook")
    public ResponseEntity<String> handleWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        orderService.handleRazorpayWebhook(payload, signature);
        return ResponseEntity.ok("Webhook processed");
    }
}
