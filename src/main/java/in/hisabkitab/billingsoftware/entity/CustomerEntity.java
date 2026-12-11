package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "tbl_customers", uniqueConstraints = {
        @UniqueConstraint(name = "uk_customer_store_phone", columnNames = {"store_id", "phone_number"})
}, indexes = {
        @Index(name = "idx_customers_store", columnList = "store_id")
})
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CustomerEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String customerId;

    @Column(name = "store_id", length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    private String name;

    @Column(name = "phone_number", nullable = false)
    private String phoneNumber;

    private String email;

    @Builder.Default
    private Integer loyaltyPoints = 0;

    @Builder.Default
    private Double totalSpent = 0.0;

    @Builder.Default
    private Integer visitCount = 0;

    @CreationTimestamp
    @Column(updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    private Timestamp updatedAt;
}
