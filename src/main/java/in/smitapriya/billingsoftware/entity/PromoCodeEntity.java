package in.smitapriya.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@Table(name = "tbl_promo_codes")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PromoCodeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String code;

    @Enumerated(EnumType.STRING)
    private DiscountType discountType;

    private Double discountValue;

    @Builder.Default
    private Double minOrderAmount = 0.0;

    private Double maxDiscountAmount;

    private LocalDate expiryDate;

    @Builder.Default
    private Boolean active = true;

    @Builder.Default
    private Integer usageCount = 0;

    @CreationTimestamp
    @Column(updatable = false)
    private Timestamp createdAt;

    public enum DiscountType {
        PERCENTAGE, FLAT
    }
}
