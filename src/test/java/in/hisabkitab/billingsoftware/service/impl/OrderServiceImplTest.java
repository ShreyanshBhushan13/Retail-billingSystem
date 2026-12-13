package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.ItemEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.InsufficientStockException;
import in.hisabkitab.billingsoftware.io.OrderRequest;
import in.hisabkitab.billingsoftware.io.OrderResponse;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.io.PaymentMethod;
import in.hisabkitab.billingsoftware.io.PaymentVerificationRequest;
import in.hisabkitab.billingsoftware.repository.ItemRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import in.hisabkitab.billingsoftware.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock private OrderEntityRepository orderEntityRepository;
    @Mock private UserRepository userRepository;
    @Mock private ItemRepository itemRepository;
    @Mock private PromoCodeService promoCodeService;
    @Mock private CustomerService customerService;
    @Mock private AuditLogService auditLogService;
    @Mock private GeminiService geminiService;
    @Mock private ItemService itemService;
    @Mock private StockMovementService stockMovementService;
    @Mock private InventoryLotService inventoryLotService;
    @Spy private StoreSettingsService storeSettingsService = new StoreSettingsService(null, null);

    @InjectMocks
    private OrderServiceImpl orderService;

    private ItemEntity sampleItem;

    @BeforeEach
    void setUp() {
        sampleItem = ItemEntity.builder()
                .itemId("item-1")
                .name("Coffee Beans")
                .price(new BigDecimal("200.00"))
                .stockQuantity(10)
                .lowStockThreshold(3)
                .gstRate(5.0)
                .build();
    }

    @Test
    void createOrder_deductsStockAndComputesServerTotals() {
        when(itemRepository.findByItemIdAndStoreIdForUpdate("item-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(sampleItem));
        doReturn(StoreSettingsEntity.builder().build())
                .when(storeSettingsService).getSettingsForStore(StoreContext.DEFAULT_STORE_ID);
        when(auditLogService.currentActor()).thenReturn("cashier@store.com");
        when(orderEntityRepository.save(any(OrderEntity.class))).thenAnswer(inv -> {
            OrderEntity o = inv.getArgument(0);
            o.setOrderId("ORD-TEST-1");
            return o;
        });

        OrderRequest req = OrderRequest.builder()
                .customerName("Aarav")
                .phoneNumber("9876543210")
                .paymentMethod("CASH")
                .subtotal(1.0) // tampered client subtotal should be ignored
                .tax(0.0)
                .grandTotal(1.0)
                .cartItems(List.of(OrderRequest.OrderItemRequest.builder()
                        .itemId("item-1")
                        .name("Coffee Beans")
                        .price(1.0)
                        .quantity(3)
                        .build()))
                .build();

        OrderResponse res = orderService.createOrder(req);

        assertEquals(7, sampleItem.getStockQuantity());
        assertEquals(600.0, res.getSubtotal());
        assertEquals(30.0, res.getTax());
        assertEquals(630.0, res.getGrandTotal());
        assertEquals(6, res.getLoyaltyPointsEarned());
        assertEquals(PaymentDetails.PaymentStatus.COMPLETED, res.getPaymentDetails().getStatus());
        verify(itemRepository).save(sampleItem);
    }

    @Test
    void createOrder_throwsInsufficientStockWhenQuantityExceedsStock() {
        when(itemRepository.findByItemIdAndStoreIdForUpdate("item-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(sampleItem));

        OrderRequest req = OrderRequest.builder()
                .customerName("Aarav")
                .phoneNumber("9876543210")
                .paymentMethod("CASH")
                .cartItems(List.of(OrderRequest.OrderItemRequest.builder()
                        .itemId("item-1")
                        .name("Coffee Beans")
                        .quantity(15)
                        .build()))
                .build();

        assertThrows(InsufficientStockException.class, () -> orderService.createOrder(req));
        assertEquals(10, sampleItem.getStockQuantity());
        verify(orderEntityRepository, never()).save(any());
    }

    @Test
    void createOrderWithExistingClientReferenceReturnsOriginalWithoutDeductingTwice() {
        OrderEntity original = OrderEntity.builder().orderId("ORD-ORIGINAL").storeId(StoreContext.DEFAULT_STORE_ID)
                .clientOrderRef("POS-ONE").customerName("Aarav").phoneNumber("9876543210")
                .items(List.of()).paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.COMPLETED).build())
                .build();
        when(orderEntityRepository.findByStoreIdAndClientOrderRef(StoreContext.DEFAULT_STORE_ID, "POS-ONE"))
                .thenReturn(Optional.of(original));

        OrderResponse result = orderService.createOrder(OrderRequest.builder().clientOrderRef("POS-ONE")
                .customerName("Aarav").phoneNumber("9876543210").paymentMethod("CASH")
                .cartItems(List.of(OrderRequest.OrderItemRequest.builder()
                        .itemId("item-1").name("Coffee Beans").quantity(1).build()))
                .build());

        assertEquals("ORD-ORIGINAL", result.getOrderId());
        verify(itemRepository, never()).findByItemIdAndStoreIdForUpdate(anyString(), anyString());
        verify(orderEntityRepository, never()).save(any());
    }

    @Test
    void deleteOrder_restoresDeductedStock() {
        OrderEntity pendingOrder = OrderEntity.builder()
                .orderId("ORD-PENDING-1")
                .paymentMethod(PaymentMethod.UPI)
                .stockDeducted(true)
                .stockRestored(false)
                .paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.PENDING).build())
                .items(List.of(OrderItemEntity.builder().itemId("item-1").quantity(4).build()))
                .build();

        when(orderEntityRepository.findByOrderIdAndStoreId("ORD-PENDING-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(pendingOrder));
        when(itemRepository.findByItemIdAndStoreIdForUpdate("item-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(sampleItem));

        orderService.deleteOrder("ORD-PENDING-1");

        assertEquals(14, sampleItem.getStockQuantity());
        assertTrue(pendingOrder.getStockRestored());
        verify(orderEntityRepository).delete(pendingOrder);
    }

    @Test
    void refundOrder_marksRefundedAndRestoresStock() {
        OrderEntity completedOrder = OrderEntity.builder()
                .orderId("ORD-DONE-1")
                .customerName("Aarav")
                .phoneNumber("9876543210")
                .grandTotal(420.0)
                .loyaltyPointsEarned(4)
                .loyaltyPointsRedeemed(0)
                .paymentMethod(PaymentMethod.CASH)
                .stockDeducted(true)
                .stockRestored(false)
                .paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.COMPLETED).build())
                .items(List.of(OrderItemEntity.builder().itemId("item-1").quantity(2).build()))
                .build();

        when(orderEntityRepository.findByOrderIdAndStoreId("ORD-DONE-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(completedOrder));
        when(itemRepository.findByItemIdAndStoreIdForUpdate("item-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(sampleItem));
        when(orderEntityRepository.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse res = orderService.refundOrder("ORD-DONE-1", "Damaged pack");

        assertEquals(PaymentDetails.PaymentStatus.REFUNDED, res.getPaymentDetails().getStatus());
        assertEquals(12, sampleItem.getStockQuantity());
        verify(customerService).revertLoyaltyForOrderForStore(StoreContext.DEFAULT_STORE_ID, "9876543210", 0, 4, 420.0);
    }

    @Test
    void verifyPaymentAcceptsValidRazorpaySignatureAndCompletesOrder() throws Exception {
        String secret = "test-secret";
        String rzpOrderId = "order_test_1";
        String paymentId = "pay_test_1";
        ReflectionTestUtils.setField(orderService, "razorpayKeySecret", secret);
        OrderEntity pending = OrderEntity.builder().orderId("ORD-PAY-1").storeId(StoreContext.DEFAULT_STORE_ID)
                .customerName("Aarav").phoneNumber("9876543210").grandTotal(210.0)
                .paymentMethod(PaymentMethod.UPI).stockDeducted(true).stockRestored(false)
                .items(List.of()).paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.PENDING).build())
                .build();
        when(orderEntityRepository.findByOrderIdAndStoreId("ORD-PAY-1", StoreContext.DEFAULT_STORE_ID)).thenReturn(Optional.of(pending));
        when(orderEntityRepository.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        doReturn(StoreSettingsEntity.builder().build()).when(storeSettingsService).getSettingsForStore(StoreContext.DEFAULT_STORE_ID);

        OrderResponse response = orderService.verifyPayment(new PaymentVerificationRequest(
                rzpOrderId, paymentId, hmac(rzpOrderId + "|" + paymentId, secret), "ORD-PAY-1"));

        assertEquals(PaymentDetails.PaymentStatus.COMPLETED, response.getPaymentDetails().getStatus());
        assertEquals(paymentId, response.getPaymentDetails().getRazorpayPaymentId());
        verify(customerService).upsertAndApplyLoyaltyForStore(StoreContext.DEFAULT_STORE_ID,
                "Aarav", "9876543210", 0, 2, 210.0);
    }

    @Test
    void webhookRejectsInvalidSignature() {
        ReflectionTestUtils.setField(orderService, "razorpayWebhookSecret", "test-webhook-secret");
        assertThrows(RuntimeException.class, () -> orderService.handleRazorpayWebhook("{}", "invalid"));
        verify(orderEntityRepository, never()).findByPaymentDetailsRazorpayOrderId(anyString());
    }

    @Test
    void webhookCapturesPaymentOnlyAfterValidSignature() throws Exception {
        String secret = "test-webhook-secret";
        ReflectionTestUtils.setField(orderService, "razorpayWebhookSecret", secret);
        String payload = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"order_id\":\"order_test_2\",\"id\":\"pay_test_2\"}}}}";
        OrderEntity pending = OrderEntity.builder().orderId("ORD-HOOK-1").storeId(StoreContext.DEFAULT_STORE_ID)
                .paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.PENDING)
                        .razorpayOrderId("order_test_2").build()).items(List.of()).build();
        when(orderEntityRepository.findByPaymentDetailsRazorpayOrderId("order_test_2")).thenReturn(Optional.of(pending));

        orderService.handleRazorpayWebhook(payload, hmac(payload, secret));

        assertEquals(PaymentDetails.PaymentStatus.COMPLETED, pending.getPaymentDetails().getStatus());
        assertEquals("pay_test_2", pending.getPaymentDetails().getRazorpayPaymentId());
        verify(orderEntityRepository).save(pending);
    }

    private static String hmac(String message, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        return java.util.HexFormat.of().formatHex(bytes);
    }
}
