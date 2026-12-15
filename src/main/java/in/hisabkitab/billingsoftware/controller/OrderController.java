package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.OrderRequest;
import in.hisabkitab.billingsoftware.io.OrderResponse;
import in.hisabkitab.billingsoftware.io.RefundRequest;
import in.hisabkitab.billingsoftware.service.OrderService;
import in.hisabkitab.billingsoftware.service.impl.OrderReceiptEmailService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;
    private final OrderReceiptEmailService orderReceiptEmailService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse createOrder(@RequestBody OrderRequest request) {
        return orderService.createOrder(request);
    }

    @PostMapping("/offline-reconcile")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse reconcileOfflinePayment(@RequestBody OfflinePaymentReconciliationRequest request) {
        return orderService.reconcileOfflinePayment(request.getOrder(), request.getPaymentReference());
    }

    @lombok.Data
    public static class OfflinePaymentReconciliationRequest {
        private OrderRequest order;
        private String paymentReference;
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOrder(@PathVariable String orderId) {
        orderService.deleteOrder(orderId);
    }

    @PostMapping("/{orderId}/email-receipt")
    @ResponseStatus(HttpStatus.OK)
    public Map<String, String> emailReceipt(@PathVariable String orderId) {
        orderReceiptEmailService.sendCompletedOrderReceipt(orderId);
        return Map.of("message", "Receipt emailed to the customer's Gmail address");
    }

    @PostMapping("/{orderId}/refund")
    public OrderResponse refundOrder(@PathVariable String orderId,
                                     @RequestBody(required = false) RefundRequest request) {
        return orderService.refundOrder(orderId, request != null ? request.getReason() : null);
    }

    @GetMapping("/latest")
    public Page<OrderResponse> getOrders(
            @RequestParam(required = false, defaultValue = "0") int pageNo,
            @RequestParam(required = false, defaultValue = "10") int pageSize,
            @RequestParam(required = false, defaultValue = "createdAt") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String orderBy,
            @RequestParam(required = false) String searchValue,
            @RequestParam(required = false) String paymentMethod,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {

        Sort sort = "ASC".equalsIgnoreCase(orderBy)
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();
        PageRequest pageable = PageRequest.of(pageNo, pageSize, sort);
        return orderService.getOrders(pageable, searchValue, paymentMethod, status, fromDate, toDate);
    }

    @PostMapping("/summarize")
    public Map<String, Object> summarizeOrders(@RequestBody(required = false) Map<String, String> body) {
        String lang = body != null ? body.get("language") : null;
        String searchValue = body != null ? body.get("searchValue") : null;
        String paymentMethod = body != null ? body.get("paymentMethod") : null;
        String status = body != null ? body.get("status") : null;
        LocalDate fromDate = parseOptionalDate(body != null ? body.get("fromDate") : null, "fromDate");
        LocalDate toDate = parseOptionalDate(body != null ? body.get("toDate") : null, "toDate");
        return orderService.summarizeOrdersStructured(lang, searchValue, paymentMethod, status, fromDate, toDate);
    }

    @GetMapping("/gst-report")
    public Map<String, Object> getGstReport(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {
        LocalDate start = fromDate;
        LocalDate end = toDate;
        if (month != null && !month.isBlank() && start == null && end == null) {
            try {
                java.time.YearMonth ym = java.time.YearMonth.parse(month.trim());
                start = ym.atDay(1);
                end = ym.atEndOfMonth();
            } catch (Exception ex) {
                throw new BusinessException("Invalid month format; expected YYYY-MM");
            }
        }
        return orderService.getGstReport(start, end);
    }

    private LocalDate parseOptionalDate(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ex) {
            throw new BusinessException("Invalid " + field + " format; expected YYYY-MM-DD");
        }
    }
}
