package in.hisabkitab.billingsoftware.service.impl;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.RazorpayOrderResponse;
import in.hisabkitab.billingsoftware.service.RazorpayService;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
@Data
public class RazorpayServiceImpl implements RazorpayService {

    private final StoreSettingsService storeSettingsService;

    @Value("${razorpay.key.id:}")
    private String razorpayKeyId;

    @Value("${razorpay.key.secret:}")
    private String razorpayKeySecret;

    @Override
    public RazorpayOrderResponse createOrder(Double amount, String currency) throws RazorpayException {
        int amountInPaise = (int) Math.round((amount != null ? amount : 0.0) * 100);
        String safeCurrency = (currency != null && !currency.isBlank()) ? currency : "INR";
        StoreSettingsEntity settings = storeSettingsService.getSettings();
        String vpa = settings.getUpiVpa() != null && !settings.getUpiVpa().isBlank()
                ? settings.getUpiVpa() : "retailpos@upi";
        String shopName = settings.getShopName() != null && !settings.getShopName().isBlank()
                ? settings.getShopName() : "Retail POS Store";

        if (razorpayKeyId == null || razorpayKeyId.isBlank()
                || razorpayKeySecret == null || razorpayKeySecret.isBlank()) {
            throw new BusinessException("Online UPI payment is temporarily unavailable. Please use Cash or try again shortly.");
        }

        RazorpayClient razorpayClient = new RazorpayClient(razorpayKeyId, razorpayKeySecret);
        JSONObject orderRequest = new JSONObject();
        orderRequest.put("amount", amountInPaise);
        orderRequest.put("currency", safeCurrency);
        orderRequest.put("receipt", "order_rcptid_" + System.currentTimeMillis());
        orderRequest.put("payment_capture", 1);

        Order order = razorpayClient.orders.create(orderRequest);
        return convertToResponse(order, vpa, shopName);
    }

    private RazorpayOrderResponse convertToResponse(Order order, String vpa, String shopName) {
        return RazorpayOrderResponse.builder()
                .id(order.get("id"))
                .entity(order.get("entity"))
                .amount(order.get("amount"))
                .currency(order.get("currency"))
                .status(order.get("status"))
                .created_at(order.get("created_at"))
                .receipt(order.get("receipt"))
                .keyId(razorpayKeyId)
                .merchantVpa(vpa)
                .merchantName(shopName)
                .build();
    }
}
