package in.smitapriya.billingsoftware.service.impl;

import in.smitapriya.billingsoftware.entity.ItemEntity;
import in.smitapriya.billingsoftware.entity.OrderEntity;
import in.smitapriya.billingsoftware.entity.OrderItemEntity;
import in.smitapriya.billingsoftware.exception.InsufficientStockException;
import in.smitapriya.billingsoftware.io.OrderRequest;
import in.smitapriya.billingsoftware.io.OrderResponse;
import in.smitapriya.billingsoftware.io.PaymentDetails;
import in.smitapriya.billingsoftware.io.PaymentMethod;
import in.smitapriya.billingsoftware.repository.ItemRepository;
import in.smitapriya.billingsoftware.repository.OrderEntityRepository;
import in.smitapriya.billingsoftware.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock private OrderEntityRepository orderEntityRepository;
    @Mock private ItemRepository itemRepository;
    @Mock private PromoCodeService promoCodeService;
    @Mock private CustomerService customerService;
    @Mock private AuditLogService auditLogService;
    @Mock private GeminiService geminiService;
    @Mock private ItemService itemService;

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
        when(itemRepository.findByItemIdForUpdate("item-1")).thenReturn(Optional.of(sampleItem));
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
        assertEquals(PaymentDetails.PaymentStatus.COMPLETED, res.getPaymentDetails().getStatus());
        verify(itemRepository).save(sampleItem);
    }

    @Test
    void createOrder_throwsInsufficientStockWhenQuantityExceedsStock() {
        when(itemRepository.findByItemIdForUpdate("item-1")).thenReturn(Optional.of(sampleItem));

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
    void deleteOrder_restoresDeductedStock() {
        OrderEntity pendingOrder = OrderEntity.builder()
                .orderId("ORD-PENDING-1")
                .paymentMethod(PaymentMethod.UPI)
                .stockDeducted(true)
                .stockRestored(false)
                .paymentDetails(PaymentDetails.builder().status(PaymentDetails.PaymentStatus.PENDING).build())
                .items(List.of(OrderItemEntity.builder().itemId("item-1").quantity(4).build()))
                .build();

        when(orderEntityRepository.findByOrderId("ORD-PENDING-1")).thenReturn(Optional.of(pendingOrder));
        when(itemRepository.findByItemIdForUpdate("item-1")).thenReturn(Optional.of(sampleItem));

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

        when(orderEntityRepository.findByOrderId("ORD-DONE-1")).thenReturn(Optional.of(completedOrder));
        when(itemRepository.findByItemIdForUpdate("item-1")).thenReturn(Optional.of(sampleItem));
        when(orderEntityRepository.save(any(OrderEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse res = orderService.refundOrder("ORD-DONE-1", "Damaged pack");

        assertEquals(PaymentDetails.PaymentStatus.REFUNDED, res.getPaymentDetails().getStatus());
        assertEquals(12, sampleItem.getStockQuantity());
        verify(customerService).revertLoyaltyForOrder("9876543210", 0, 4, 420.0);
    }
}
