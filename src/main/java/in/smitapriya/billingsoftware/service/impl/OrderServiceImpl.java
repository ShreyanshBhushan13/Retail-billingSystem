package in.smitapriya.billingsoftware.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.razorpay.Utils;
import in.smitapriya.billingsoftware.entity.ItemEntity;
import in.smitapriya.billingsoftware.entity.OrderEntity;
import in.smitapriya.billingsoftware.entity.OrderItemEntity;
import in.smitapriya.billingsoftware.entity.PromoCodeEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.exception.InsufficientStockException;
import in.smitapriya.billingsoftware.exception.ResourceNotFoundException;
import in.smitapriya.billingsoftware.io.*;
import in.smitapriya.billingsoftware.repository.ItemRepository;
import in.smitapriya.billingsoftware.repository.OrderEntityRepository;
import in.smitapriya.billingsoftware.service.*;
import in.smitapriya.billingsoftware.specification.OrderSpecification;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class OrderServiceImpl implements OrderService {

    private final OrderEntityRepository orderEntityRepository;
    private final ItemRepository itemRepository;
    private final PromoCodeService promoCodeService;
    private final CustomerService customerService;
    private final AuditLogService auditLogService;
    private final GeminiService geminiService;
    private final ItemService itemService;

    @Value("${razorpay.key.secret:}")
    private String razorpayKeySecret;

    @Value("${razorpay.webhook.secret:}")
    private String razorpayWebhookSecret;

    @Override
    @Transactional
    public OrderResponse createOrder(OrderRequest request) {
        if (request.getCartItems() == null || request.getCartItems().isEmpty()) {
            throw new BusinessException("Cart cannot be empty");
        }
        if (request.getCustomerName() == null || request.getCustomerName().isBlank()) {
            throw new BusinessException("Customer name is required");
        }
        if (request.getPhoneNumber() == null || request.getPhoneNumber().isBlank()) {
            throw new BusinessException("Phone number is required");
        }

        PaymentMethod paymentMethod;
        try {
            paymentMethod = PaymentMethod.valueOf(request.getPaymentMethod().trim().toUpperCase());
        } catch (Exception e) {
            throw new BusinessException("Invalid payment method: " + request.getPaymentMethod());
        }

        List<OrderItemEntity> orderItems = new ArrayList<>();
        double subtotal = 0.0;
        double rawTax = 0.0;

        for (OrderRequest.OrderItemRequest cartItem : request.getCartItems()) {
            if (cartItem.getQuantity() == null || cartItem.getQuantity() <= 0) {
                throw new BusinessException("Quantity must be positive for item: " + cartItem.getName());
            }

            ItemEntity item = itemRepository.findByItemIdForUpdate(cartItem.getItemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + cartItem.getItemId()));

            int available = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
            if (available < cartItem.getQuantity()) {
                throw new InsufficientStockException(
                        "Insufficient stock for '" + item.getName() + "'. Available: " + available);
            }

            // Deduct stock atomically under pessimistic lock
            item.setStockQuantity(available - cartItem.getQuantity());
            itemRepository.save(item);

            double unitPrice = item.getPrice().doubleValue();
            double lineTotal = unitPrice * cartItem.getQuantity();
            double gstRate = item.getGstRate() != null ? item.getGstRate() : 5.0;
            double lineTax = roundTwo(lineTotal * (gstRate / 100.0));

            subtotal += lineTotal;
            rawTax += lineTax;

            orderItems.add(OrderItemEntity.builder()
                    .itemId(item.getItemId())
                    .name(item.getName())
                    .price(unitPrice)
                    .quantity(cartItem.getQuantity())
                    .gstRate(gstRate)
                    .taxAmount(lineTax)
                    .build());
        }

        subtotal = roundTwo(subtotal);
        double discountAmount = 0.0;
        String appliedPromo = null;

        if (request.getPromoCode() != null && !request.getPromoCode().isBlank()) {
            PromoCodeEntity promo = promoCodeService.validatePromoEntity(request.getPromoCode(), subtotal);
            discountAmount += promoCodeService.calculateDiscount(promo, subtotal);
            promoCodeService.incrementUsage(promo);
            appliedPromo = promo.getCode();
        }

        int redeemPoints = request.getLoyaltyPointsToRedeem() != null
                ? Math.max(0, request.getLoyaltyPointsToRedeem()) : 0;
        if (redeemPoints > 0) {
            double remainingAfterPromo = Math.max(0.0, subtotal - discountAmount);
            int maxRedeemable = (int) Math.floor(remainingAfterPromo);
            redeemPoints = Math.min(redeemPoints, maxRedeemable);
            discountAmount += redeemPoints;
        }

        discountAmount = roundTwo(Math.min(discountAmount, subtotal));
        double netSubtotal = roundTwo(Math.max(0.0, subtotal - discountAmount));
        double tax = subtotal > 0 ? roundTwo(rawTax * (netSubtotal / subtotal)) : 0.0;
        double grandTotal = roundTwo(netSubtotal + tax);

        PaymentDetails paymentDetails = buildPaymentDetails(paymentMethod, request, grandTotal);

        OrderEntity newOrder = OrderEntity.builder()
                .customerName(request.getCustomerName().trim())
                .phoneNumber(request.getPhoneNumber().trim())
                .subtotal(subtotal)
                .discountAmount(discountAmount)
                .tax(tax)
                .grandTotal(grandTotal)
                .promoCode(appliedPromo)
                .loyaltyPointsRedeemed(redeemPoints)
                .loyaltyPointsEarned(0)
                .cashierEmail(auditLogService.currentActor())
                .paymentMethod(paymentMethod)
                .paymentDetails(paymentDetails)
                .stockDeducted(true)
                .stockRestored(false)
                .items(orderItems)
                .build();

        if (paymentMethod == PaymentMethod.CASH) {
            int earned = (int) Math.floor(grandTotal / 100.0);
            newOrder.setLoyaltyPointsEarned(earned);
            customerService.upsertAndApplyLoyalty(
                    newOrder.getCustomerName(), newOrder.getPhoneNumber(), redeemPoints, grandTotal);
        }

        newOrder = orderEntityRepository.save(newOrder);
        auditLogService.log("CREATE_ORDER", "ORDER", newOrder.getOrderId(),
                "Created " + paymentMethod + " order total=₹" + grandTotal + " items=" + orderItems.size());

        return convertToResponse(newOrder);
    }

    private PaymentDetails buildPaymentDetails(PaymentMethod method, OrderRequest req, double grandTotal) {
        if (method == PaymentMethod.CASH) {
            double tendered = req.getCashTendered() != null && req.getCashTendered() >= grandTotal
                    ? req.getCashTendered() : grandTotal;
            return PaymentDetails.builder()
                    .status(PaymentDetails.PaymentStatus.COMPLETED)
                    .cashAmount(grandTotal)
                    .upiAmount(0.0)
                    .cashTendered(roundTwo(tendered))
                    .changeReturned(roundTwo(Math.max(0.0, tendered - grandTotal)))
                    .build();
        }
        if (method == PaymentMethod.SPLIT) {
            double cashAmt = req.getCashAmount() != null ? req.getCashAmount() : 0.0;
            double upiAmt = req.getUpiAmount() != null ? req.getUpiAmount() : 0.0;
            if (cashAmt < 0 || upiAmt <= 0 || Math.abs((cashAmt + upiAmt) - grandTotal) > 1.0) {
                throw new BusinessException("Split cash + UPI amounts must equal grand total ₹" + grandTotal);
            }
            double tendered = req.getCashTendered() != null && req.getCashTendered() >= cashAmt
                    ? req.getCashTendered() : cashAmt;
            return PaymentDetails.builder()
                    .status(PaymentDetails.PaymentStatus.PENDING)
                    .cashAmount(roundTwo(cashAmt))
                    .upiAmount(roundTwo(upiAmt))
                    .cashTendered(roundTwo(tendered))
                    .changeReturned(roundTwo(Math.max(0.0, tendered - cashAmt)))
                    .build();
        }
        return PaymentDetails.builder()
                .status(PaymentDetails.PaymentStatus.PENDING)
                .cashAmount(0.0)
                .upiAmount(grandTotal)
                .build();
    }

    @Override
    @Transactional
    public void deleteOrder(String orderId) {
        OrderEntity existingOrder = orderEntityRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        restoreStockIfNeeded(existingOrder);
        orderEntityRepository.delete(existingOrder);
        auditLogService.log("DELETE_ORDER", "ORDER", orderId,
                "Deleted order and restored stock if applicable");
    }

    @Override
    @Transactional
    public OrderResponse refundOrder(String orderId, String reason) {
        OrderEntity order = orderEntityRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        if (order.getPaymentDetails() == null
                || order.getPaymentDetails().getStatus() != PaymentDetails.PaymentStatus.COMPLETED) {
            throw new BusinessException("Only completed orders can be refunded");
        }

        restoreStockIfNeeded(order);
        customerService.revertLoyaltyForOrder(
                order.getPhoneNumber(),
                order.getLoyaltyPointsRedeemed() != null ? order.getLoyaltyPointsRedeemed() : 0,
                order.getLoyaltyPointsEarned() != null ? order.getLoyaltyPointsEarned() : 0,
                order.getGrandTotal() != null ? order.getGrandTotal() : 0.0);

        order.getPaymentDetails().setStatus(PaymentDetails.PaymentStatus.REFUNDED);
        order.getPaymentDetails().setRefundReason(reason != null && !reason.isBlank() ? reason.trim() : "Customer return");
        order.getPaymentDetails().setRefundedAt(LocalDateTime.now());
        order = orderEntityRepository.save(order);

        auditLogService.log("REFUND_ORDER", "ORDER", orderId,
                "Refunded order total=₹" + order.getGrandTotal() + " reason=" + order.getPaymentDetails().getRefundReason());
        return convertToResponse(order);
    }

    private void restoreStockIfNeeded(OrderEntity order) {
        if (Boolean.TRUE.equals(order.getStockDeducted()) && !Boolean.TRUE.equals(order.getStockRestored())) {
            for (OrderItemEntity oi : order.getItems()) {
                itemRepository.findByItemIdForUpdate(oi.getItemId()).ifPresent(item -> {
                    int current = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
                    item.setStockQuantity(current + (oi.getQuantity() != null ? oi.getQuantity() : 0));
                    itemRepository.save(item);
                });
            }
            order.setStockRestored(true);
        }
    }

    @Override
    @Transactional
    public OrderResponse verifyPayment(PaymentVerificationRequest request) {
        OrderEntity existingOrder = orderEntityRepository.findByOrderId(request.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + request.getOrderId()));

        if (!verifyRazorpaySignature(
                request.getRazorPayOrderId(),
                request.getRazorpayPaymentId(),
                request.getRazorpaySignature())) {
            if (existingOrder.getPaymentDetails() != null) {
                existingOrder.getPaymentDetails().setStatus(PaymentDetails.PaymentStatus.FAILED);
            }
            restoreStockIfNeeded(existingOrder);
            orderEntityRepository.save(existingOrder);
            throw new BusinessException("Payment signature verification failed");
        }

        PaymentDetails paymentDetails = existingOrder.getPaymentDetails();
        if (paymentDetails == null) {
            paymentDetails = new PaymentDetails();
            existingOrder.setPaymentDetails(paymentDetails);
        }
        paymentDetails.setRazorpayOrderId(request.getRazorPayOrderId());
        paymentDetails.setRazorpayPaymentId(request.getRazorpayPaymentId());
        paymentDetails.setRazorpaySignature(request.getRazorpaySignature());

        if (paymentDetails.getStatus() != PaymentDetails.PaymentStatus.COMPLETED) {
            paymentDetails.setStatus(PaymentDetails.PaymentStatus.COMPLETED);
            int redeemed = existingOrder.getLoyaltyPointsRedeemed() != null
                    ? existingOrder.getLoyaltyPointsRedeemed() : 0;
            int earned = (int) Math.floor(
                    (existingOrder.getGrandTotal() != null ? existingOrder.getGrandTotal() : 0.0) / 100.0);
            existingOrder.setLoyaltyPointsEarned(earned);
            customerService.upsertAndApplyLoyalty(
                    existingOrder.getCustomerName(),
                    existingOrder.getPhoneNumber(),
                    redeemed,
                    existingOrder.getGrandTotal() != null ? existingOrder.getGrandTotal() : 0.0);
        }

        existingOrder = orderEntityRepository.save(existingOrder);
        auditLogService.log("VERIFY_PAYMENT", "ORDER", existingOrder.getOrderId(),
                "Verified Razorpay payment " + request.getRazorpayPaymentId());
        return convertToResponse(existingOrder);
    }

    @Override
    @Transactional
    public void handleRazorpayWebhook(String payload, String signature) {
        if (razorpayWebhookSecret == null || razorpayWebhookSecret.isBlank()) {
            throw new BusinessException("Razorpay webhook secret is not configured");
        }
        try {
            boolean valid = Utils.verifyWebhookSignature(payload, signature, razorpayWebhookSecret);
            if (!valid) {
                throw new BusinessException("Invalid Razorpay webhook signature");
            }
            JSONObject event = new JSONObject(payload);
            String eventType = event.optString("event");
            if ("payment.captured".equals(eventType)) {
                JSONObject paymentEntity = event.getJSONObject("payload")
                        .getJSONObject("payment").getJSONObject("entity");
                String rzpOrderId = paymentEntity.optString("order_id");
                String rzpPaymentId = paymentEntity.optString("id");
                orderEntityRepository.findByPaymentDetailsRazorpayOrderId(rzpOrderId).ifPresent(order -> {
                    if (order.getPaymentDetails().getStatus() != PaymentDetails.PaymentStatus.COMPLETED) {
                        order.getPaymentDetails().setRazorpayPaymentId(rzpPaymentId);
                        order.getPaymentDetails().setStatus(PaymentDetails.PaymentStatus.COMPLETED);
                        orderEntityRepository.save(order);
                        auditLogService.log("WEBHOOK_CAPTURE", "ORDER", order.getOrderId(),
                                "Captured via Razorpay webhook: " + rzpPaymentId);
                    }
                });
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Failed to process Razorpay webhook: " + e.getMessage());
        }
    }

    private boolean verifyRazorpaySignature(String razorpayOrderId, String razorpayPaymentId, String razorpaySignature) {
        if (razorpayKeySecret == null || razorpayKeySecret.isBlank()) {
            return razorpayOrderId != null && razorpayOrderId.startsWith("order_demo_");
        }
        if (razorpayOrderId == null || razorpayPaymentId == null || razorpaySignature == null) {
            return false;
        }
        try {
            JSONObject options = new JSONObject();
            options.put("razorpay_order_id", razorpayOrderId);
            options.put("razorpay_payment_id", razorpayPaymentId);
            options.put("razorpay_signature", razorpaySignature);
            return Utils.verifyPaymentSignature(options, razorpayKeySecret);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public Double sumSalesByDate(LocalDate date) {
        return orderEntityRepository.sumSalesBetween(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    @Override
    public Long countByOrderDate(LocalDate date) {
        return orderEntityRepository.countOrdersBetween(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    @Override
    public Page<OrderResponse> getOrders(Pageable pageable, String searchValue, String paymentMethod,
                                         String status, LocalDate fromDate, LocalDate toDate) {
        Specification<OrderEntity> specs = OrderSpecification.search(
                searchValue, paymentMethod, status, fromDate, toDate);
        return orderEntityRepository.findAll(specs, pageable).map(this::convertToResponse);
    }

    @Override
    public List<OrderResponse> findRecentOrders() {
        return orderEntityRepository.findRecentOrders(PageRequest.of(0, 5))
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public DashboardResponse getDashboardAnalytics() {
        return getDashboardAnalytics(null);
    }

    @Override
    public DashboardResponse getDashboardAnalytics(Integer requestedYear) {
        LocalDate today = LocalDate.now();
        int targetYear = (requestedYear != null && requestedYear >= 2000 && requestedYear <= 2100)
                ? requestedYear : today.getYear();

        Double todaySale = sumSalesByDate(today);
        Long todayCount = countByOrderDate(today);
        Double totalRevenue = orderEntityRepository.sumTotalCompletedRevenue();
        List<OrderResponse> recentOrders = findRecentOrders();
        List<ItemResponse> lowStockItems = itemService.fetchLowStockItems();

        LocalDateTime thirtyDaysAgo = today.minusDays(29).atStartOfDay();
        List<OrderEntity> recentCompleted = orderEntityRepository
                .findByCreatedAtAfterOrderByCreatedAtDesc(thirtyDaysAgo)
                .stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .toList();

        // 7-day daily chart
        Map<LocalDate, List<OrderEntity>> byDate = recentCompleted.stream()
                .filter(o -> !o.getCreatedAt().toLocalDate().isBefore(today.minusDays(6)))
                .collect(Collectors.groupingBy(o -> o.getCreatedAt().toLocalDate()));

        List<DashboardResponse.DailySalesPoint> salesLast7Days = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            List<OrderEntity> dayOrders = byDate.getOrDefault(d, List.of());
            double rev = roundTwo(dayOrders.stream()
                    .mapToDouble(o -> o.getGrandTotal() != null ? o.getGrandTotal() : 0.0)
                    .sum());
            salesLast7Days.add(DashboardResponse.DailySalesPoint.builder()
                    .date(d.toString())
                    .revenue(rev)
                    .orderCount((long) dayOrders.size())
                    .build());
        }

        // All completed orders for Monthly (in selected year) & Yearly aggregation
        List<OrderEntity> allCompleted = orderEntityRepository.findAllCompletedOrders();
        Set<Integer> yearSet = new TreeSet<>(Comparator.reverseOrder());
        yearSet.add(today.getYear());
        yearSet.add(today.getYear() - 1);
        yearSet.add(today.getYear() - 2);
        yearSet.add(targetYear);

        Map<Integer, List<OrderEntity>> ordersByMonthInTargetYear = new HashMap<>();
        Map<Integer, List<OrderEntity>> ordersByYear = new TreeMap<>();
        double monthRevenueNow = 0.0;
        long monthCountNow = 0L;
        double yearRevenueNow = 0.0;
        long yearCountNow = 0L;
        double cashEarnedAll = 0.0;
        double upiEarnedAll = 0.0;

        for (OrderEntity o : allCompleted) {
            if (o.getCreatedAt() == null) continue;
            int y = o.getCreatedAt().getYear();
            int m = o.getCreatedAt().getMonthValue();
            double amt = o.getGrandTotal() != null ? o.getGrandTotal() : 0.0;
            yearSet.add(y);
            ordersByYear.computeIfAbsent(y, k -> new ArrayList<>()).add(o);
            if (y == targetYear) {
                ordersByMonthInTargetYear.computeIfAbsent(m, k -> new ArrayList<>()).add(o);
            }
            if (y == today.getYear()) {
                yearRevenueNow += amt;
                yearCountNow++;
                if (m == today.getMonthValue()) {
                    monthRevenueNow += amt;
                    monthCountNow++;
                }
            }
            if (o.getPaymentMethod() == PaymentMethod.CASH) {
                cashEarnedAll += amt;
            } else if (o.getPaymentMethod() == PaymentMethod.UPI) {
                upiEarnedAll += amt;
            } else if (o.getPaymentMethod() == PaymentMethod.SPLIT) {
                double cPart = o.getPaymentDetails() != null && o.getPaymentDetails().getCashAmount() != null
                        ? o.getPaymentDetails().getCashAmount() : 0.0;
                double uPart = o.getPaymentDetails() != null && o.getPaymentDetails().getUpiAmount() != null
                        ? o.getPaymentDetails().getUpiAmount() : Math.max(0.0, amt - cPart);
                cashEarnedAll += cPart;
                upiEarnedAll += uPart;
            }
        }
        long totalCompletedCount = allCompleted.size();
        double safeTotalRev = totalRevenue != null ? roundTwo(totalRevenue) : 0.0;
        double avgOrderVal = totalCompletedCount > 0 ? roundTwo(safeTotalRev / totalCompletedCount) : 0.0;

        List<DashboardResponse.PeriodSalesPoint> monthlySales = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            List<OrderEntity> mOrders = ordersByMonthInTargetYear.getOrDefault(month, List.of());
            double rev = roundTwo(mOrders.stream()
                    .mapToDouble(o -> o.getGrandTotal() != null ? o.getGrandTotal() : 0.0)
                    .sum());
            String shortMonth = Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
            monthlySales.add(DashboardResponse.PeriodSalesPoint.builder()
                    .periodKey(String.format("%d-%02d", targetYear, month))
                    .label(shortMonth)
                    .revenue(rev)
                    .orderCount((long) mOrders.size())
                    .build());
        }

        int minChartYear = Math.min(today.getYear() - 4, ordersByYear.keySet().stream().min(Integer::compareTo).orElse(today.getYear() - 4));
        int maxChartYear = Math.max(today.getYear(), targetYear);
        List<DashboardResponse.PeriodSalesPoint> yearlySales = new ArrayList<>();
        for (int y = Math.max(minChartYear, maxChartYear - 4); y <= maxChartYear; y++) {
            List<OrderEntity> yOrders = ordersByYear.getOrDefault(y, List.of());
            double rev = roundTwo(yOrders.stream()
                    .mapToDouble(o -> o.getGrandTotal() != null ? o.getGrandTotal() : 0.0)
                    .sum());
            yearlySales.add(DashboardResponse.PeriodSalesPoint.builder()
                    .periodKey(String.valueOf(y))
                    .label(String.valueOf(y))
                    .revenue(rev)
                    .orderCount((long) yOrders.size())
                    .build());
        }

        // Payment breakdown
        Map<String, Double> paymentBreakdown = new LinkedHashMap<>();
        paymentBreakdown.put("CASH", 0.0);
        paymentBreakdown.put("UPI", 0.0);
        paymentBreakdown.put("SPLIT", 0.0);
        for (OrderEntity o : recentCompleted) {
            if (o.getPaymentMethod() != null) {
                String key = o.getPaymentMethod().name();
                paymentBreakdown.put(key, roundTwo(
                        paymentBreakdown.getOrDefault(key, 0.0) + (o.getGrandTotal() != null ? o.getGrandTotal() : 0.0)));
            }
        }

        // Top selling items
        Map<String, DashboardResponse.TopItemStat> itemStats = new HashMap<>();
        for (OrderEntity o : recentCompleted) {
            for (OrderItemEntity oi : o.getItems()) {
                DashboardResponse.TopItemStat stat = itemStats.computeIfAbsent(
                        oi.getItemId() != null ? oi.getItemId() : oi.getName(),
                        k -> DashboardResponse.TopItemStat.builder()
                                .itemId(oi.getItemId())
                                .name(oi.getName())
                                .quantitySold(0)
                                .revenue(0.0)
                                .build());
                int q = oi.getQuantity() != null ? oi.getQuantity() : 0;
                double lineRev = (oi.getPrice() != null ? oi.getPrice() : 0.0) * q;
                stat.setQuantitySold(stat.getQuantitySold() + q);
                stat.setRevenue(roundTwo(stat.getRevenue() + lineRev));
            }
        }
        List<DashboardResponse.TopItemStat> topSelling = itemStats.values().stream()
                .sorted(Comparator.comparingInt(DashboardResponse.TopItemStat::getQuantitySold).reversed())
                .limit(5)
                .toList();

        return DashboardResponse.builder()
                .todaySales(todaySale != null ? roundTwo(todaySale) : 0.0)
                .todayOrderCount(todayCount != null ? todayCount : 0L)
                .monthSales(roundTwo(monthRevenueNow))
                .monthOrderCount(monthCountNow)
                .yearSales(roundTwo(yearRevenueNow))
                .yearOrderCount(yearCountNow)
                .totalRevenue(safeTotalRev)
                .totalCompletedOrders(totalCompletedCount)
                .averageOrderValue(avgOrderVal)
                .cashEarnedTotal(roundTwo(cashEarnedAll))
                .upiEarnedTotal(roundTwo(upiEarnedAll))
                .lowStockCount(lowStockItems.size())
                .recentOrders(recentOrders)
                .lowStockItems(lowStockItems)
                .salesLast7Days(salesLast7Days)
                .selectedYear(targetYear)
                .availableYears(new ArrayList<>(yearSet))
                .monthlySales(monthlySales)
                .yearlySales(yearlySales)
                .paymentBreakdown(paymentBreakdown)
                .topSellingItems(topSelling)
                .build();
    }

    @Override
    public Map<String, Object> summarizeOrdersStructured() {
        return summarizeOrdersStructured("English");
    }

    @Override
    public Map<String, Object> summarizeOrdersStructured(String language) {
        String targetLang = (language == null || language.isBlank()) ? "English" : language.trim();
        DashboardResponse analytics = getDashboardAnalytics();
        LocalDateTime thirtyDaysAgo = LocalDate.now().minusDays(30).atStartOfDay();
        List<OrderEntity> recentOrders = orderEntityRepository.findByCreatedAtAfterOrderByCreatedAtDesc(thirtyDaysAgo);

        long completedCount = recentOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .count();
        long refundedCount = recentOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.REFUNDED)
                .count();
        double avgOrderValue = completedCount > 0
                ? roundTwo(analytics.getSalesLast7Days().stream().mapToDouble(DashboardResponse.DailySalesPoint::getRevenue).sum()
                / Math.max(1, analytics.getSalesLast7Days().stream().mapToLong(DashboardResponse.DailySalesPoint::getOrderCount).sum()))
                : 0.0;

        try {
            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> aggregatedContext = new LinkedHashMap<>();
            aggregatedContext.put("todaySales", analytics.getTodaySales());
            aggregatedContext.put("todayOrders", analytics.getTodayOrderCount());
            aggregatedContext.put("totalLifetimeRevenue", analytics.getTotalRevenue());
            aggregatedContext.put("last30DaysCompletedOrders", completedCount);
            aggregatedContext.put("last30DaysRefundedOrders", refundedCount);
            aggregatedContext.put("averageOrderValue7d", avgOrderValue);
            aggregatedContext.put("paymentBreakdown30d", analytics.getPaymentBreakdown());
            aggregatedContext.put("salesLast7Days", analytics.getSalesLast7Days());
            aggregatedContext.put("topSellingItems30d", analytics.getTopSellingItems());
            aggregatedContext.put("lowStockAlerts", analytics.getLowStockItems().stream()
                    .map(i -> Map.of("name", i.getName(), "stock", i.getStockQuantity(), "threshold", i.getLowStockThreshold()))
                    .toList());

            String prompt = """
                    You are an expert retail POS business analyst.
                    Write all string values ("headline", "highlights", "topProductsInsight", "restockAlerts", "growthRecommendations") in %s language (keep JSON keys in English).
                    Analyze the aggregated store metrics below and return a JSON object with this exact schema:
                    {
                      "headline": "1-sentence executive summary with key numbers",
                      "highlights": ["3 to 4 crisp bullet insights with exact INR figures"],
                      "topProductsInsight": "Short commentary on best sellers and category/product momentum",
                      "restockAlerts": ["Urgent low-stock items to reorder or 'All inventory healthy'"],
                      "growthRecommendations": ["2 to 3 actionable recommendations for the store owner"]
                    }

                    Aggregated Store Metrics:
                    """.formatted(targetLang) + mapper.writeValueAsString(aggregatedContext);

            String json = geminiService.generateJson(prompt);
            Map<String, Object> parsed = mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            parsed.put("source", "gemini-ai");
            return parsed;
        } catch (Exception e) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("headline",
                    "Today's sales ₹" + analytics.getTodaySales() + " across "
                            + analytics.getTodayOrderCount() + " order(s); lifetime revenue ₹"
                            + analytics.getTotalRevenue() + ".");
            fallback.put("highlights", List.of(
                    "30-day completed orders: " + completedCount + " (Refunded: " + refundedCount + ")",
                    "7-day average order value: ₹" + avgOrderValue,
                    "Payment mix (30d): " + analytics.getPaymentBreakdown()));
            fallback.put("topProductsInsight", analytics.getTopSellingItems().isEmpty()
                    ? "No completed product sales recorded in the last 30 days."
                    : "Top seller: " + analytics.getTopSellingItems().get(0).getName()
                      + " (" + analytics.getTopSellingItems().get(0).getQuantitySold() + " units sold).");
            fallback.put("restockAlerts", analytics.getLowStockItems().isEmpty()
                    ? List.of("All inventory healthy")
                    : analytics.getLowStockItems().stream()
                      .map(i -> i.getName() + " (Stock: " + i.getStockQuantity() + ")")
                      .toList());
            fallback.put("growthRecommendations", List.of(
                    "Promote combo deals on top-selling items using promo codes.",
                    "Restock low-inventory SKUs before weekend traffic."));
            fallback.put("source", "live-metrics-fallback");
            return fallback;
        }
    }

    @Override
    @Transactional
    public int expireStalePendingOrders() {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(15);
        List<OrderEntity> stale = orderEntityRepository
                .findByPaymentDetailsStatusAndCreatedAtBefore(PaymentDetails.PaymentStatus.PENDING, cutoff);
        int count = 0;
        for (OrderEntity order : stale) {
            restoreStockIfNeeded(order);
            order.getPaymentDetails().setStatus(PaymentDetails.PaymentStatus.FAILED);
            orderEntityRepository.save(order);
            count++;
        }
        if (count > 0) {
            auditLogService.log("AUTO_EXPIRE_ORDERS", "ORDER", "BATCH",
                    "Expired " + count + " stale pending orders and restored stock");
        }
        return count;
    }

    private OrderResponse convertToResponse(OrderEntity order) {
        return OrderResponse.builder()
                .orderId(order.getOrderId())
                .customerName(order.getCustomerName())
                .phoneNumber(order.getPhoneNumber())
                .subtotal(order.getSubtotal())
                .discountAmount(order.getDiscountAmount() != null ? order.getDiscountAmount() : 0.0)
                .tax(order.getTax())
                .grandTotal(order.getGrandTotal())
                .promoCode(order.getPromoCode())
                .loyaltyPointsRedeemed(order.getLoyaltyPointsRedeemed() != null ? order.getLoyaltyPointsRedeemed() : 0)
                .loyaltyPointsEarned(order.getLoyaltyPointsEarned() != null ? order.getLoyaltyPointsEarned() : 0)
                .cashierEmail(order.getCashierEmail())
                .paymentMethod(order.getPaymentMethod())
                .items(order.getItems().stream()
                        .map(this::convertToItemResponse)
                        .collect(Collectors.toList()))
                .paymentDetails(order.getPaymentDetails())
                .createdAt(order.getCreatedAt())
                .build();
    }

    private OrderResponse.OrderItemResponse convertToItemResponse(OrderItemEntity item) {
        return OrderResponse.OrderItemResponse.builder()
                .itemId(item.getItemId())
                .name(item.getName())
                .price(item.getPrice())
                .quantity(item.getQuantity())
                .gstRate(item.getGstRate())
                .taxAmount(item.getTaxAmount())
                .build();
    }

    private double roundTwo(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
