package in.hisabkitab.billingsoftware.service;

import com.razorpay.RazorpayException;
import in.hisabkitab.billingsoftware.io.RazorpayOrderResponse;

public interface RazorpayService {
    RazorpayOrderResponse createOrder(Double amount, String currency) throws RazorpayException;
}
