package in.smitapriya.billingsoftware.entity;

import in.smitapriya.billingsoftware.io.PaymentDetails;
import in.smitapriya.billingsoftware.io.PaymentMethod;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tbl_orders")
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

    private String customerName;
    private String phoneNumber;
    private Double subtotal;
    private Double discountAmount;
    private Double tax;
    private Double grandTotal;
    private String promoCode;
    private Integer loyaltyPointsRedeemed;
    private Integer loyaltyPointsEarned;
    private String cashierEmail;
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
        if (this.orderId == null) {
            this.orderId = "ORD-" + System.currentTimeMillis() + "-"
                    + java.util.UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        }
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
