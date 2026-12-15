package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.io.DashboardResponse;
import in.hisabkitab.billingsoftware.io.OrderRequest;
import in.hisabkitab.billingsoftware.io.OrderResponse;
import in.hisabkitab.billingsoftware.io.PaymentVerificationRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface OrderService {
    OrderResponse createOrder(OrderRequest request);
    OrderResponse reconcileOfflinePayment(OrderRequest request, String paymentReference);
    void deleteOrder(String orderId);
    OrderResponse refundOrder(String orderId, String reason);
    OrderResponse verifyPayment(PaymentVerificationRequest request);
    void handleRazorpayWebhook(String payload, String signature);
    Double sumSalesByDate(LocalDate date);
    Long countByOrderDate(LocalDate date);
    Page<OrderResponse> getOrders(Pageable pageable, String searchValue, String paymentMethod, String status, LocalDate fromDate, LocalDate toDate);
    List<OrderResponse> findRecentOrders();
    List<OrderResponse> findOrdersByPhone(String phoneNumber);
    List<OrderResponse> findOrdersByCustomer(String phoneNumber, String customerName);
    DashboardResponse getDashboardAnalytics();
    DashboardResponse getDashboardAnalytics(Integer year);
    Map<String, Object> summarizeOrdersStructured();
    Map<String, Object> summarizeOrdersStructured(String language);
    Map<String, Object> summarizeOrdersStructured(
            String language,
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate);
    int expireStalePendingOrders();
    Map<String, Object> getGstReport(LocalDate fromDate, LocalDate toDate);
}
