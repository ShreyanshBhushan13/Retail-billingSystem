package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.io.PaymentMethod;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tbl_orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_orders_store_client_ref", columnNames = {"store_id", "client_order_ref"})
}, indexes = {
        @Index(name = "idx_orders_store_created", columnList = "store_id, created_at")
})
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class OrderEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String orderId;

    @Column(name = "client_order_ref", length = 64)
    private String clientOrderRef;

    @Column(name = "store_id", length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    private String customerName;
    private String phoneNumber;
    @Column(name = "customer_email", length = 190)
    private String customerEmail;
    private Double subtotal;
    private Double discountAmount;
    private Double tax;
    private Double roundOffAmount;
    private Double grandTotal;
    private String promoCode;
    private Integer loyaltyPointsRedeemed;
    private Integer loyaltyPointsEarned;
    private String cashierEmail;
    private String cashierName;
    private LocalDateTime createdAt;

    @Builder.Default
    private Boolean stockDeducted = false;

    @Builder.Default
    private Boolean stockRestored = false;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "order_id")
    @Builder.Default
    private List<OrderItemEntity> items = new ArrayList<>();

    @Embedded
    private PaymentDetails paymentDetails;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    @PrePersist
    protected void onCreate() {
        if (this.storeId == null || this.storeId.isBlank()) {
            this.storeId = StoreContext.getStoreId();
        }
        if (this.orderId == null) {
            this.orderId = "ORD-" + System.currentTimeMillis() + "-"
                    + java.util.UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
