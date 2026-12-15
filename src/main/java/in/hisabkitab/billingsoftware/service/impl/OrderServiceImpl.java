package in.hisabkitab.billingsoftware.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.razorpay.Utils;
import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemLotAllocationEntity;
import in.hisabkitab.billingsoftware.entity.PromoCodeEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.InsufficientStockException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.*;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import in.hisabkitab.billingsoftware.service.*;
import in.hisabkitab.billingsoftware.specification.OrderSpecification;
import in.hisabkitab.billingsoftware.util.IndianMobileNumber;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
    private final UserRepository userRepository;
    private final ItemRepository itemRepository;
    private final PromoCodeService promoCodeService;
    private final CustomerService customerService;
    private final AuditLogService auditLogService;
    private final GeminiService geminiService;
    private final ItemService itemService;
    private final StockMovementService stockMovementService;
    private final StoreSettingsService storeSettingsService;
    private final InventoryLotService inventoryLotService;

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
        String customerPhone = IndianMobileNumber.requireValid(request.getPhoneNumber().trim());
        String customerEmail = normalizeCustomerGmail(request.getCustomerEmail());

        PaymentMethod paymentMethod;
        try {
            paymentMethod = PaymentMethod.valueOf(request.getPaymentMethod().trim().toUpperCase());
        } catch (Exception e) {
            throw new BusinessException("Invalid payment method: " + request.getPaymentMethod());
        }

        String storeId = StoreContext.getStoreId();
        if (request.getClientOrderRef() != null && !request.getClientOrderRef().isBlank()) {
            String clientOrderRef = request.getClientOrderRef().trim();
            if (clientOrderRef.length() > 64) throw new BusinessException("Client order reference is too long");
            Optional<OrderEntity> previouslyCreated = orderEntityRepository.findByStoreIdAndClientOrderRef(storeId, clientOrderRef);
            if (previouslyCreated.isPresent()) return convertToResponse(previouslyCreated.get());
            request.setClientOrderRef(clientOrderRef);
        }
        String orderId = "ORD-" + System.currentTimeMillis() + "-"
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        List<OrderItemEntity> orderItems = new ArrayList<>();
        double subtotal = 0.0;
        double rawTax = 0.0;

        for (OrderRequest.OrderItemRequest cartItem : request.getCartItems()) {
            if (cartItem.getQuantity() == null || cartItem.getQuantity() <= 0) {
                throw new BusinessException("Quantity must be positive for item: " + cartItem.getName());
            }

            ItemEntity item = itemRepository.findByItemIdAndStoreIdForUpdate(cartItem.getItemId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Item not found: " + cartItem.getItemId()));
            if (Boolean.TRUE.equals(item.getArchived())) {
                throw new ResourceNotFoundException("Item is archived: " + cartItem.getItemId());
            }

            int unitsPerPack = (Boolean.TRUE.equals(cartItem.getSoldInPack())
                    && item.getUnitsPerPack() != null && item.getUnitsPerPack() > 1)
                    ? item.getUnitsPerPack()
                    : 1;
            int deductQty = cartItem.getQuantity() * unitsPerPack;

            int available = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
            if (available < deductQty) {
                throw new InsufficientStockException(
                        "Insufficient stock for '" + item.getName() + "'. Available: " + available + " " +
                                (item.getBaseUnit() != null ? item.getBaseUnit() : "pcs"));
            }

            List<OrderItemLotAllocationEntity> lotAllocations;
            // The item lock serializes competing checkouts; lot locks preserve FEFO ordering.
            lotAllocations = inventoryLotService.allocateFefo(storeId, item, deductQty, available, orderId);
            item.setStockQuantity(available - deductQty);
            itemRepository.save(item);

            double catalogPrice = roundTwo(item.getPrice().doubleValue() * unitsPerPack);
            double unitPrice = catalogPrice;
            if (cartItem.getCustomUnitPrice() != null
                    && Math.abs(cartItem.getCustomUnitPrice() - catalogPrice) > 0.009) {
                if (!isCurrentActorAdmin()) {
                    throw new BusinessException("Only Store Admins can adjust item prices at checkout");
                }
                if (cartItem.getCustomUnitPrice() < 0) {
                    throw new BusinessException("Adjusted price cannot be negative");
                }
                unitPrice = roundTwo(cartItem.getCustomUnitPrice());
            }

            String unitLabel = unitsPerPack > 1 && item.getPackUnit() != null && !item.getPackUnit().isBlank()
                    ? item.getPackUnit()
                    : (item.getBaseUnit() != null && !item.getBaseUnit().isBlank() ? item.getBaseUnit() : "pcs");

            double lineGross = roundTwo(unitPrice * cartItem.getQuantity());
            double lineDiscount = cartItem.getLineDiscountAmount() != null
                    ? roundTwo(Math.max(0.0, cartItem.getLineDiscountAmount()))
                    : 0.0;
            if (lineDiscount > 0.0) {
                if (!isCurrentActorAdmin()) {
                    throw new BusinessException("Only Store Admins can apply per-item discounts");
                }
                lineDiscount = Math.min(lineDiscount, lineGross);
            }

            double lineTotal = roundTwo(Math.max(0.0, lineGross - lineDiscount));
            double gstRate = item.getGstRate() != null ? item.getGstRate() : 5.0;
            double lineTax = roundTwo(lineTotal * (gstRate / 100.0));

            subtotal += lineTotal;
            rawTax += lineTax;

            OrderItemEntity orderItem = OrderItemEntity.builder()
                    .itemId(item.getItemId())
                    .name(item.getName())
                    .hsnCode(item.getHsnCode())
                    .price(unitPrice)
                    .lineDiscountAmount(lineDiscount)
                    .quantity(cartItem.getQuantity())
                    .gstRate(gstRate)
                    .taxAmount(lineTax)
                    .unitLabel(unitLabel)
                    .packMultiplier(unitsPerPack)
                    .lotAllocations(lotAllocations)
                    .build();
            lotAllocations.forEach(allocation -> allocation.setOrderItem(orderItem));
            orderItems.add(orderItem);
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

        StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
        int requestedRedeem = request.getLoyaltyPointsToRedeem() != null
                ? Math.max(0, request.getLoyaltyPointsToRedeem()) : 0;
        double remainingAfterPromo = Math.max(0.0, subtotal - discountAmount);
        StoreSettingsService.LoyaltyRedemption redemption =
                storeSettingsService.resolveLoyaltyRedemption(store, requestedRedeem, remainingAfterPromo);
        int redeemPoints = redemption.pointsRedeemed();
        discountAmount += redemption.discountRupees();

        discountAmount = roundTwo(Math.min(discountAmount, subtotal));
        double netSubtotal = roundTwo(Math.max(0.0, subtotal - discountAmount));
        double tax = subtotal > 0 ? roundTwo(rawTax * (netSubtotal / subtotal)) : 0.0;
        double rawGrandTotal = roundTwo(netSubtotal + tax);
        double roundOffAmount = 0.0;
        double grandTotal = rawGrandTotal;
        if (Boolean.TRUE.equals(request.getApplyRoundOff())) {
            double roundedTotal = Math.round(rawGrandTotal);
            roundOffAmount = roundTwo(roundedTotal - rawGrandTotal);
            grandTotal = roundTwo(roundedTotal);
        }

        PaymentDetails paymentDetails = buildPaymentDetails(paymentMethod, request, grandTotal);

        String cashierEmail = auditLogService.currentActor();
        String cashierName = resolveCashierName(cashierEmail);
        OrderEntity newOrder = OrderEntity.builder()
                .orderId(orderId)
                .clientOrderRef(request.getClientOrderRef())
                .storeId(storeId)
                .customerName(request.getCustomerName().trim())
                .phoneNumber(customerPhone)
                .customerEmail(customerEmail)
                .subtotal(subtotal)
                .discountAmount(discountAmount)
                .tax(tax)
                .roundOffAmount(roundOffAmount)
                .grandTotal(grandTotal)
                .promoCode(appliedPromo)
                .loyaltyPointsRedeemed(redeemPoints)
                .loyaltyPointsEarned(0)
                .cashierEmail(cashierEmail)
                .cashierName(cashierName)
                .paymentMethod(paymentMethod)
                .paymentDetails(paymentDetails)
                .stockDeducted(true)
                .stockRestored(false)
                .items(orderItems)
                .build();

        if (paymentMethod == PaymentMethod.CASH) {
            int earned = storeSettingsService.calculateEarnedLoyaltyPoints(store, grandTotal);
            newOrder.setLoyaltyPointsEarned(earned);
            customerService.upsertAndApplyLoyaltyForStore(
                    storeId, newOrder.getCustomerName(), newOrder.getPhoneNumber(), redeemPoints, earned, grandTotal);
        }

        newOrder = orderEntityRepository.save(newOrder);
        auditLogService.log("CREATE_ORDER", "ORDER", newOrder.getOrderId(),
                "Created " + paymentMethod + " order total=₹" + grandTotal + " items=" + orderItems.size());

        OrderResponse response = convertToResponse(newOrder);
        return response;
    }

    @Override
    @Transactional
    public OrderResponse reconcileOfflinePayment(OrderRequest request, String paymentReference) {
        if (request == null || request.getClientOrderRef() == null || request.getClientOrderRef().isBlank()) {
            throw new BusinessException("Offline bill reference is required");
        }
        String reference = paymentReference == null ? "" : paymentReference.trim();
        if (reference.isBlank() || reference.length() > 120) {
            throw new BusinessException("Enter a valid UPI transaction reference");
        }
        PaymentMethod method;
        try {
            method = PaymentMethod.valueOf(request.getPaymentMethod().trim().toUpperCase());
        } catch (Exception ex) {
            throw new BusinessException("Only UPI or split bills can be manually reconciled");
        }
        if (method != PaymentMethod.UPI && method != PaymentMethod.SPLIT) {
            throw new BusinessException("Only UPI or split bills can be manually reconciled");
        }

        OrderResponse created = createOrder(request);
        OrderEntity order = orderEntityRepository.findByOrderIdAndStoreId(created.getOrderId(), StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + created.getOrderId()));
        PaymentDetails details = order.getPaymentDetails();
        if (details == null) {
            throw new BusinessException("Payment details are missing for this bill");
        }
        if (details.getStatus() == PaymentDetails.PaymentStatus.COMPLETED) {
            if (!reference.equals(details.getManualPaymentReference())) {
                throw new BusinessException("This offline bill has already been reconciled");
            }
            return convertToResponse(order);
        }
        details.setManualPaymentReference(reference);
        details.setStatus(PaymentDetails.PaymentStatus.COMPLETED);
        StoreSettingsEntity store = storeSettingsService.getSettingsForStore(order.getStoreId());
        int redeemed = order.getLoyaltyPointsRedeemed() != null ? order.getLoyaltyPointsRedeemed() : 0;
        double orderTotal = order.getGrandTotal() != null ? order.getGrandTotal() : 0.0;
        int earned = storeSettingsService.calculateEarnedLoyaltyPoints(store, orderTotal);
        order.setLoyaltyPointsEarned(earned);
        customerService.upsertAndApplyLoyaltyForStore(
                order.getStoreId(), order.getCustomerName(), order.getPhoneNumber(), redeemed, earned, orderTotal);
        order = orderEntityRepository.save(order);
        auditLogService.log("RECONCILE_OFFLINE_PAYMENT", "ORDER", order.getOrderId(),
                "Manually confirmed " + method + " payment; reference=" + reference);
        return convertToResponse(order);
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
        OrderEntity existingOrder = orderEntityRepository.findByOrderIdAndStoreId(orderId, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        restoreStockIfNeeded(existingOrder);
        orderEntityRepository.delete(existingOrder);
        auditLogService.log("DELETE_ORDER", "ORDER", orderId,
                "Deleted order and restored stock if applicable");
    }

    @Override
    @Transactional
    public OrderResponse refundOrder(String orderId, String reason) {
        String storeId = StoreContext.getStoreId();
        OrderEntity order = orderEntityRepository.findByOrderIdAndStoreId(orderId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));

        if (order.getPaymentDetails() == null
                || order.getPaymentDetails().getStatus() != PaymentDetails.PaymentStatus.COMPLETED) {
            throw new BusinessException("Only completed orders can be refunded");
        }

        restoreStockIfNeeded(order);
        customerService.revertLoyaltyForOrderForStore(
                storeId,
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
            String orderStoreId = order.getStoreId() != null ? order.getStoreId() : StoreContext.getStoreId();
            for (OrderItemEntity oi : order.getItems()) {
                itemRepository.findByItemIdAndStoreIdForUpdate(oi.getItemId(), orderStoreId).ifPresent(item -> {
                    int current = item.getStockQuantity() != null ? item.getStockQuantity() : 0;
                    int mult = oi.getPackMultiplier() != null && oi.getPackMultiplier() > 0 ? oi.getPackMultiplier() : 1;
                    int restored = (oi.getQuantity() != null ? oi.getQuantity() : 0) * mult;
                    List<OrderItemLotAllocationEntity> allocations = oi.getLotAllocations() == null
                            ? List.of() : oi.getLotAllocations();
                    int lotRestored = allocations.isEmpty() ? 0 : inventoryLotService.restoreAllocations(
                            orderStoreId, item, allocations, current, order.getOrderId(), "SALE_REVERSAL");
                    item.setStockQuantity(current + (allocations.isEmpty() ? restored : lotRestored));
                    itemRepository.save(item);
                    if (allocations.isEmpty()) {
                        stockMovementService.recordForStore(orderStoreId, item.getItemId(), item.getName(), "SALE_REVERSAL",
                                restored, current, current + restored, order.getOrderId());
                    }
                });
            }
            order.setStockRestored(true);
        }
    }

    @Override
    @Transactional
    public OrderResponse verifyPayment(PaymentVerificationRequest request) {
        String storeId = StoreContext.getStoreId();
        OrderEntity existingOrder = orderEntityRepository.findByOrderIdAndStoreId(request.getOrderId(), storeId)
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

        boolean completedNow = paymentDetails.getStatus() != PaymentDetails.PaymentStatus.COMPLETED;
        if (completedNow) {
            paymentDetails.setStatus(PaymentDetails.PaymentStatus.COMPLETED);
            StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
            int redeemed = existingOrder.getLoyaltyPointsRedeemed() != null
                    ? existingOrder.getLoyaltyPointsRedeemed() : 0;
            double orderTotal = existingOrder.getGrandTotal() != null ? existingOrder.getGrandTotal() : 0.0;
            int earned = storeSettingsService.calculateEarnedLoyaltyPoints(store, orderTotal);
            existingOrder.setLoyaltyPointsEarned(earned);
            customerService.upsertAndApplyLoyaltyForStore(
                    storeId,
                    existingOrder.getCustomerName(),
                    existingOrder.getPhoneNumber(),
                    redeemed,
                    earned,
                    orderTotal);
        }

        existingOrder = orderEntityRepository.save(existingOrder);
        auditLogService.log("VERIFY_PAYMENT", "ORDER", existingOrder.getOrderId(),
                "Verified Razorpay payment " + request.getRazorpayPaymentId());
        OrderResponse response = convertToResponse(existingOrder);
        return response;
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
                        auditLogService.logForStore(order.getStoreId(), "WEBHOOK_CAPTURE", "ORDER", order.getOrderId(),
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
            return false;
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
        return orderEntityRepository.sumSalesBetweenForStore(
                StoreContext.getStoreId(), date.atStartOfDay(), date.plusDays(1).atStartOfDay());
    }

    @Override
    public Long countByOrderDate(LocalDate date) {
        return orderEntityRepository.countOrdersBetweenForStore(
                StoreContext.getStoreId(), date.atStartOfDay(), date.plusDays(1).atStartOfDay());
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
        return orderEntityRepository.findRecentOrdersForStore(StoreContext.getStoreId(), PageRequest.of(0, 5))
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<OrderResponse> findOrdersByPhone(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.isBlank()) return List.of();
        return orderEntityRepository.findByStoreIdAndPhoneNumberOrderByCreatedAtDesc(StoreContext.getStoreId(), phoneNumber.trim())
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public List<OrderResponse> findOrdersByCustomer(String phoneNumber, String customerName) {
        String storeId = StoreContext.getStoreId();
        List<OrderEntity> orders;
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            orders = orderEntityRepository.findByStoreIdAndPhoneNumberOrderByCreatedAtDesc(storeId, phoneNumber.trim());
        } else if (customerName != null && !customerName.isBlank()) {
            orders = orderEntityRepository.findByStoreIdAndCustomerNameIgnoreCaseOrderByCreatedAtDesc(storeId, customerName.trim());
        } else {
            return List.of();
        }
        return orders.stream().map(this::convertToResponse).collect(Collectors.toList());
    }

    @Override
    public DashboardResponse getDashboardAnalytics() {
        return getDashboardAnalytics(null);
    }

    @Override
    public DashboardResponse getDashboardAnalytics(Integer requestedYear) {
        String storeId = StoreContext.getStoreId();
        LocalDate today = LocalDate.now();
        int targetYear = (requestedYear != null && requestedYear >= 2000 && requestedYear <= 2100)
                ? requestedYear : today.getYear();

        Double todaySale = sumSalesByDate(today);
        Long todayCount = countByOrderDate(today);
        Double totalRevenue = orderEntityRepository.sumTotalCompletedRevenueForStore(storeId);
        List<OrderResponse> recentOrders = findRecentOrders();
        List<ItemResponse> lowStockItems = itemService.fetchLowStockItems();

        LocalDateTime thirtyDaysAgo = today.minusDays(29).atStartOfDay();
        List<OrderEntity> recentCompleted = orderEntityRepository
                .findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(storeId, thirtyDaysAgo)
                .stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .toList();
        int todayUnitsSold = recentCompleted.stream()
                .filter(order -> order.getCreatedAt() != null && order.getCreatedAt().toLocalDate().equals(today))
                .flatMap(order -> order.getItems().stream())
                .mapToInt(item -> item.getQuantity() != null ? item.getQuantity() : 0)
                .sum();
        int totalActiveItems = itemRepository.findActiveItemsByStoreId(storeId).size();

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
        List<OrderEntity> allCompleted = orderEntityRepository.findAllCompletedOrdersForStore(storeId);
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
                .todayUnitsSold(todayUnitsSold)
                .totalActiveItems(totalActiveItems)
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
        return summarizeOrdersStructured(language, null, null, null, null, null);
    }

    @Override
    public Map<String, Object> summarizeOrdersStructured(
            String language,
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException("From date cannot be after To date");
        }
        String targetLang = (language == null || language.isBlank()) ? "English" : language.trim();
        boolean hasSearch = searchValue != null && !searchValue.isBlank();
        boolean hasPayment = paymentMethod != null && !paymentMethod.isBlank() && !"ALL".equalsIgnoreCase(paymentMethod);
        boolean hasStatus = status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status);
        boolean hasFilters = hasSearch || hasPayment || hasStatus || fromDate != null || toDate != null;

        if (hasFilters) {
            return summarizeFilteredOrders(targetLang, searchValue, paymentMethod, status, fromDate, toDate);
        }

        DashboardResponse analytics = getDashboardAnalytics();
        LocalDateTime thirtyDaysAgo = LocalDate.now().minusDays(30).atStartOfDay();
        List<OrderEntity> recentOrders = orderEntityRepository
                .findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(StoreContext.getStoreId(), thirtyDaysAgo);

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
            aggregatedContext.put("scope", "Overall Store Summary");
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
                    You are a helpful retail store business advisor.
                    Write all string values ("headline", "highlights", "topProductsInsight", "restockAlerts", "growthRecommendations") in %s language (keep JSON keys in English).
                    Use plain, easy-to-read shop-owner language without technical terms like SKU, JSON, or database.
                    Analyze the store metrics below and return a JSON object with this exact schema:
                    {
                      "headline": "1-sentence store summary with key figures",
                      "highlights": ["3 to 4 crisp bullet insights with clean INR figures"],
                      "topProductsInsight": "Short note on best-selling products and momentum",
                      "restockAlerts": ["Low-stock items to reorder or 'All inventory healthy'"],
                      "growthRecommendations": ["2 to 3 practical suggestions for the store owner"]
                    }

                    Store Metrics:
                    """.formatted(targetLang) + mapper.writeValueAsString(aggregatedContext);

            String json = geminiService.generateJson(prompt);
            Map<String, Object> parsed = mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            parsed.put("source", "gemini-ai");
            parsed.put("filtered", false);
            parsed.put("periodLabel", "Overall Store Summary");
            parsed.put("matchedOrderCount", analytics.getTotalCompletedOrders());
            return parsed;
        } catch (Exception e) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("headline",
                    "Today's sales are " + formatInr(analytics.getTodaySales()) + " across "
                            + analytics.getTodayOrderCount() + " bill(s), with "
                            + formatInr(analytics.getTotalRevenue()) + " in total store sales.");
            fallback.put("highlights", List.of(
                    "Last 30 days: " + completedCount + " completed order(s)"
                            + (refundedCount > 0 ? " (" + refundedCount + " refunded)" : ""),
                    "Average bill value (last 7 days): " + formatInr(avgOrderValue),
                    "Payment breakdown (last 30 days): " + formatPaymentMix(analytics.getPaymentBreakdown())));
            fallback.put("topProductsInsight", analytics.getTopSellingItems().isEmpty()
                    ? "No completed product sales recorded in the last 30 days."
                    : analytics.getTopSellingItems().get(0).getName()
                      + " is the top seller with " + analytics.getTopSellingItems().get(0).getQuantitySold() + " units sold.");
            fallback.put("restockAlerts", analytics.getLowStockItems().isEmpty()
                    ? List.of("All products are well stocked")
                    : analytics.getLowStockItems().stream()
                      .map(i -> i.getName() + " (" + i.getStockQuantity() + " left)")
                      .toList());
            fallback.put("growthRecommendations", List.of(
                    "Bundle popular products together with store promo codes.",
                    "Restock low-inventory items before the weekend rush."));
            fallback.put("source", "live-metrics-fallback");
            fallback.put("filtered", false);
            fallback.put("periodLabel", "Overall Store Summary");
            fallback.put("matchedOrderCount", analytics.getTotalCompletedOrders());
            return fallback;
        }
    }

    private Map<String, Object> summarizeFilteredOrders(
            String targetLang,
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate) {
        String periodLabel = buildFilterPeriodLabel(searchValue, paymentMethod, status, fromDate, toDate);
        List<OrderEntity> matchedOrders = orderEntityRepository.findAll(
                OrderSpecification.search(searchValue, paymentMethod, status, fromDate, toDate));
        List<ItemResponse> lowStockItems = itemService.fetchLowStockItems();

        List<OrderEntity> completed = matchedOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.COMPLETED)
                .toList();
        long refundedCount = matchedOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.REFUNDED)
                .count();
        long pendingCount = matchedOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.PENDING)
                .count();
        long failedCount = matchedOrders.stream()
                .filter(o -> o.getPaymentDetails() != null
                        && o.getPaymentDetails().getStatus() == PaymentDetails.PaymentStatus.FAILED)
                .count();

        double completedRevenue = roundTwo(completed.stream()
                .mapToDouble(o -> o.getGrandTotal() != null ? o.getGrandTotal() : 0.0)
                .sum());
        double avgOrderValue = completed.isEmpty() ? 0.0 : roundTwo(completedRevenue / completed.size());

        Map<String, Double> paymentBreakdown = new LinkedHashMap<>();
        paymentBreakdown.put("CASH", 0.0);
        paymentBreakdown.put("UPI", 0.0);
        paymentBreakdown.put("SPLIT", 0.0);
        for (OrderEntity o : completed) {
            if (o.getPaymentMethod() != null) {
                paymentBreakdown.merge(o.getPaymentMethod().name(),
                        o.getGrandTotal() != null ? o.getGrandTotal() : 0.0, Double::sum);
            }
        }
        paymentBreakdown.replaceAll((k, v) -> roundTwo(v));

        Map<String, DashboardResponse.TopItemStat> itemStats = new HashMap<>();
        for (OrderEntity o : completed) {
            for (OrderItemEntity oi : o.getItems()) {
                DashboardResponse.TopItemStat stat = itemStats.computeIfAbsent(
                        oi.getItemId(),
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

        if (!matchedOrders.isEmpty()) {
            try {
                ObjectMapper mapper = new ObjectMapper();
                Map<String, Object> filteredContext = new LinkedHashMap<>();
                filteredContext.put("selectedFilterPeriod", periodLabel);
                filteredContext.put("matchedOrdersTotal", matchedOrders.size());
                filteredContext.put("completedOrders", completed.size());
                filteredContext.put("refundedOrders", refundedCount);
                filteredContext.put("pendingOrders", pendingCount);
                filteredContext.put("failedOrders", failedCount);
                filteredContext.put("completedSalesRevenue", completedRevenue);
                filteredContext.put("averageCompletedBillValue", avgOrderValue);
                filteredContext.put("paymentBreakdown", paymentBreakdown);
                filteredContext.put("topSellingItemsInSelection", topSelling);
                filteredContext.put("lowStockAlerts", lowStockItems.stream()
                        .map(i -> Map.of("name", i.getName(), "stock", i.getStockQuantity(), "threshold", i.getLowStockThreshold()))
                        .toList());

                String prompt = """
                        You are a helpful retail store business advisor.
                        Write all string values ("headline", "highlights", "topProductsInsight", "restockAlerts", "growthRecommendations") in %s language (keep JSON keys in English).
                        IMPORTANT: Report ONLY on the selected filter/date range shown in "selectedFilterPeriod". Do NOT mention lifetime revenue or today's sales unless that matches the filter.
                        Use plain, easy-to-read shop-owner language without technical terms like SKU, JSON, or database.
                        Analyze the filtered order metrics below and return a JSON object with this exact schema:
                        {
                          "headline": "1-sentence summary specifically for the selected date/filter with exact revenue & order counts",
                          "highlights": ["3 to 4 crisp bullet insights with clean INR figures for the filtered period"],
                          "topProductsInsight": "Short note on best-selling products during this selection",
                          "restockAlerts": ["Low-stock items to reorder or 'All inventory healthy'"],
                          "growthRecommendations": ["2 to 3 practical suggestions based on this selection"]
                        }

                        Filtered Metrics:
                        """.formatted(targetLang) + mapper.writeValueAsString(filteredContext);

                String json = geminiService.generateJson(prompt);
                Map<String, Object> parsed = mapper.readValue(json, new TypeReference<Map<String, Object>>() {});
                parsed.put("source", "gemini-ai");
                parsed.put("filtered", true);
                parsed.put("periodLabel", periodLabel);
                parsed.put("matchedOrderCount", matchedOrders.size());
                return parsed;
            } catch (Exception ignored) {
                // Fall back to exact filtered metrics below
            }
        }

        Map<String, Object> fallback = new LinkedHashMap<>();
        if (matchedOrders.isEmpty()) {
            fallback.put("headline", "No orders found for " + periodLabel + ".");
            fallback.put("highlights", List.of(
                    "Selected filter (" + periodLabel + ") matched 0 orders.",
                    "Completed sales revenue in this selection: ₹0",
                    "Try clearing the filters or picking a wider date range."));
            fallback.put("topProductsInsight", "No product sales recorded for " + periodLabel + ".");
        } else {
            fallback.put("headline",
                    "For " + periodLabel + ", completed sales total " + formatInr(completedRevenue)
                            + " across " + completed.size() + " completed order(s)"
                            + (matchedOrders.size() != completed.size()
                                ? " (" + matchedOrders.size() + " total matched)" : "")
                            + ".");
            fallback.put("highlights", List.of(
                    "Matched orders (" + periodLabel + "): " + matchedOrders.size()
                            + " total — " + completed.size() + " completed"
                            + (refundedCount > 0 ? ", " + refundedCount + " refunded" : "")
                            + (pendingCount > 0 ? ", " + pendingCount + " pending" : "")
                            + (failedCount > 0 ? ", " + failedCount + " failed" : ""),
                    "Average completed bill value: " + formatInr(avgOrderValue),
                    "Payment breakdown: " + formatPaymentMix(paymentBreakdown)));
            fallback.put("topProductsInsight", topSelling.isEmpty()
                    ? "No completed product sales in this filtered period."
                    : topSelling.get(0).getName()
                      + " led sales with " + topSelling.get(0).getQuantitySold() + " units sold ("
                      + formatInr(topSelling.get(0).getRevenue()) + ").");
        }
        fallback.put("restockAlerts", lowStockItems.isEmpty()
                ? List.of("All products are well stocked")
                : lowStockItems.stream()
                  .map(i -> i.getName() + " (" + i.getStockQuantity() + " left)")
                  .toList());
        fallback.put("growthRecommendations", matchedOrders.isEmpty()
                ? List.of(
                        "Widen the date range or clear payment/status filters to compare nearby days.",
                        "Run a quick weekend promo to boost footfall on quiet days.")
                : List.of(
                        "Promote top-selling items from this period with targeted combo discounts.",
                        "Keep sufficient stock for high-demand items before the next rush."));
        fallback.put("source", "live-metrics-fallback");
        fallback.put("filtered", true);
        fallback.put("periodLabel", periodLabel);
        fallback.put("matchedOrderCount", matchedOrders.size());
        return fallback;
    }

    private String buildFilterPeriodLabel(
            String searchValue,
            String paymentMethod,
            String status,
            LocalDate fromDate,
            LocalDate toDate) {
        List<String> parts = new ArrayList<>();
        if (fromDate != null && toDate != null) {
            parts.add(fromDate.equals(toDate) ? fromDate.toString() : fromDate + " to " + toDate);
        } else if (fromDate != null) {
            parts.add("From " + fromDate);
        } else if (toDate != null) {
            parts.add("Up to " + toDate);
        }
        if (paymentMethod != null && !paymentMethod.isBlank() && !"ALL".equalsIgnoreCase(paymentMethod)) {
            parts.add(paymentMethod.trim().toUpperCase(Locale.ROOT));
        }
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            parts.add(status.trim().toUpperCase(Locale.ROOT));
        }
        if (searchValue != null && !searchValue.isBlank()) {
            parts.add("\"" + searchValue.trim() + "\"");
        }
        return String.join(" • ", parts);
    }

    private String formatInr(double amount) {
        java.text.NumberFormat nf = java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        nf.setMinimumFractionDigits(0);
        nf.setMaximumFractionDigits(2);
        return "₹" + nf.format(roundTwo(amount));
    }

    private String formatPaymentMix(Map<String, Double> breakdown) {
        if (breakdown == null || breakdown.isEmpty()) {
            return "No payments recorded yet";
        }
        return breakdown.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue() > 0)
                .map(entry -> switch (entry.getKey().toUpperCase(Locale.ROOT)) {
                    case "CASH" -> "Cash " + formatInr(entry.getValue());
                    case "UPI" -> "UPI " + formatInr(entry.getValue());
                    case "SPLIT" -> "Split " + formatInr(entry.getValue());
                    default -> entry.getKey() + " " + formatInr(entry.getValue());
                })
                .collect(Collectors.collectingAndThen(
                        Collectors.joining(" • "),
                        text -> text.isBlank() ? "No payments recorded yet" : text));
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
            auditLogService.logForStore(order.getStoreId(), "AUTO_EXPIRE_ORDERS", "ORDER", order.getOrderId(),
                    "Expired stale pending order and restored stock");
            count++;
        }
        return count;
    }

    private OrderResponse convertToResponse(OrderEntity order) {
        return OrderResponse.builder()
                .orderId(order.getOrderId())
                .customerName(order.getCustomerName())
                .phoneNumber(order.getPhoneNumber())
                .customerEmail(order.getCustomerEmail())
                .subtotal(order.getSubtotal())
                .discountAmount(order.getDiscountAmount() != null ? order.getDiscountAmount() : 0.0)
                .tax(order.getTax())
                .roundOffAmount(order.getRoundOffAmount() != null ? order.getRoundOffAmount() : 0.0)
                .grandTotal(order.getGrandTotal())
                .promoCode(order.getPromoCode())
                .loyaltyPointsRedeemed(order.getLoyaltyPointsRedeemed() != null ? order.getLoyaltyPointsRedeemed() : 0)
                .loyaltyPointsEarned(order.getLoyaltyPointsEarned() != null ? order.getLoyaltyPointsEarned() : 0)
                .cashierEmail(order.getCashierEmail())
                .cashierName(order.getCashierName() != null ? order.getCashierName()
                        : resolveCashierName(order.getCashierEmail()))
                .paymentMethod(order.getPaymentMethod())
                .items(order.getItems().stream()
                        .map(this::convertToItemResponse)
                        .collect(Collectors.toList()))
                .paymentDetails(order.getPaymentDetails())
                .createdAt(order.getCreatedAt())
                .build();
    }

    private String resolveCashierName(String loginId) {
        if (loginId == null || loginId.isBlank()) return null;
        return userRepository.findByEmailIgnoreCase(loginId)
                .or(() -> userRepository.findByUserId(loginId))
                .map(UserEntity::getName)
                .orElse(null);
    }

    private OrderResponse.OrderItemResponse convertToItemResponse(OrderItemEntity item) {
        return OrderResponse.OrderItemResponse.builder()
                .itemId(item.getItemId())
                .name(item.getName())
                .hsnCode(item.getHsnCode())
                .price(item.getPrice())
                .lineDiscountAmount(item.getLineDiscountAmount() != null ? item.getLineDiscountAmount() : 0.0)
                .quantity(item.getQuantity())
                .gstRate(item.getGstRate())
                .taxAmount(item.getTaxAmount())
                .unitLabel(item.getUnitLabel())
                .packMultiplier(item.getPackMultiplier())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getGstReport(LocalDate fromDate, LocalDate toDate) {
        LocalDate start = fromDate != null ? fromDate : LocalDate.now().withDayOfMonth(1);
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        if (end.isBefore(start)) {
            throw new BusinessException("To date cannot be before From date");
        }
        String storeId = StoreContext.getStoreId();
        Specification<OrderEntity> spec = OrderSpecification.searchForStore(
                storeId, null, null, "COMPLETED", start, end);
        List<OrderEntity> orders = orderEntityRepository.findAll(spec);

        Map<Double, double[]> slabMap = new TreeMap<>();
        Map<String, double[]> hsnMap = new TreeMap<>();
        double totalTaxable = 0.0;
        double totalCgst = 0.0;
        double totalSgst = 0.0;
        double totalTax = 0.0;
        double totalGross = 0.0;

        for (OrderEntity order : orders) {
            double ordSubtotal = order.getSubtotal() != null ? order.getSubtotal() : 0.0;
            double ordDiscount = order.getDiscountAmount() != null ? order.getDiscountAmount() : 0.0;
            double netRatio = ordSubtotal > 0 ? Math.max(0.0, (ordSubtotal - ordDiscount) / ordSubtotal) : 1.0;

            for (OrderItemEntity item : order.getItems()) {
                int qty = item.getQuantity() != null ? item.getQuantity() : 0;
                double unitPrice = item.getPrice() != null ? item.getPrice() : 0.0;
                double lineDisc = item.getLineDiscountAmount() != null ? item.getLineDiscountAmount() : 0.0;
                double lineGross = Math.max(0.0, unitPrice * qty - lineDisc);
                double taxable = roundTwo(lineGross * netRatio);
                double rate = item.getGstRate() != null ? item.getGstRate() : 5.0;
                double taxAmt = roundTwo(taxable * (rate / 100.0));
                double cgst = roundTwo(taxAmt / 2.0);
                double sgst = roundTwo(taxAmt - cgst);
                double gross = roundTwo(taxable + taxAmt);

                double[] s = slabMap.computeIfAbsent(rate, k -> new double[6]);
                s[0] += taxable;
                s[1] += cgst;
                s[2] += sgst;
                s[3] += taxAmt;
                s[4] += gross;
                s[5] += qty;

                String hsn = (item.getHsnCode() != null && !item.getHsnCode().isBlank())
                        ? item.getHsnCode().trim().toUpperCase()
                        : "UNSPECIFIED";
                String hsnKey = hsn + "|" + rate;
                double[] h = hsnMap.computeIfAbsent(hsnKey, k -> new double[5]);
                h[0] += qty;
                h[1] += taxable;
                h[2] += cgst;
                h[3] += sgst;
                h[4] += taxAmt;

                totalTaxable += taxable;
                totalCgst += cgst;
                totalSgst += sgst;
                totalTax += taxAmt;
                totalGross += gross;
            }
        }

        List<Map<String, Object>> slabSummary = new ArrayList<>();
        for (Map.Entry<Double, double[]> e : slabMap.entrySet()) {
            double[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("gstRate", e.getKey());
            row.put("taxableValue", roundTwo(v[0]));
            row.put("cgst", roundTwo(v[1]));
            row.put("sgst", roundTwo(v[2]));
            row.put("totalTax", roundTwo(v[3]));
            row.put("grossSales", roundTwo(v[4]));
            row.put("itemUnits", (int) v[5]);
            slabSummary.add(row);
        }

        List<Map<String, Object>> hsnSummary = new ArrayList<>();
        for (Map.Entry<String, double[]> e : hsnMap.entrySet()) {
            String[] parts = e.getKey().split("\\|", 2);
            double[] v = e.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("hsnCode", parts[0]);
            row.put("gstRate", Double.parseDouble(parts[1]));
            row.put("quantity", (int) v[0]);
            row.put("taxableValue", roundTwo(v[1]));
            row.put("cgst", roundTwo(v[2]));
            row.put("sgst", roundTwo(v[3]));
            row.put("totalTax", roundTwo(v[4]));
            hsnSummary.add(row);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("taxableValue", roundTwo(totalTaxable));
        totals.put("cgst", roundTwo(totalCgst));
        totals.put("sgst", roundTwo(totalSgst));
        totals.put("totalTax", roundTwo(totalTax));
        totals.put("grossSales", roundTwo(totalGross));

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("fromDate", start.toString());
        report.put("toDate", end.toString());
        report.put("completedOrders", orders.size());
        report.put("slabSummary", slabSummary);
        report.put("hsnSummary", hsnSummary);
        report.put("totals", totals);
        return report;
    }

    private boolean isCurrentActorAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private String normalizeCustomerGmail(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return null;
        }
        String email = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (!email.matches("^[a-z0-9.]+(?:\\+[a-z0-9._-]+)?@gmail\\.com$")
                || email.startsWith(".") || email.endsWith(".") || email.contains("..")) {
            throw new BusinessException("Enter a valid Gmail address for the receipt");
        }
        return email;
    }

    private double roundTwo(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
