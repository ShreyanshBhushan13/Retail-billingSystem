package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "tbl_inventory_lots", indexes = {
        @Index(name = "idx_inventory_lot_store_item_expiry", columnList = "store_id, item_id, expiry_date, id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InventoryLotEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false, length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    @Column(name = "item_id", nullable = false, length = 64)
    private String itemId;

    @Column(name = "batch_number", length = 64)
    private String batchNumber;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(nullable = false)
    @Builder.Default
    private Integer quantity = 0;

    @Column(name = "unit_cost", precision = 12, scale = 2)
    private BigDecimal unitCost;

    @Column(length = 96)
    private String reference;

    @CreationTimestamp
    @Column(name = "received_at", nullable = false, updatable = false)
    private LocalDateTime receivedAt;
}
