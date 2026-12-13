package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "tbl_stock_movements", indexes = {
        @Index(name = "idx_stock_movement_item_created", columnList = "item_id, created_at"),
        @Index(name = "idx_stock_movement_created", columnList = "created_at"),
        @Index(name = "idx_stock_movement_store_created", columnList = "store_id, created_at")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockMovementEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    @Column(name = "item_id", nullable = false)
    private String itemId;

    @Column(nullable = false)
    private String itemName;

    @Column(nullable = false)
    private String movementType;

    @Column(nullable = false)
    private Integer quantityDelta;

    @Column(nullable = false)
    private Integer quantityBefore;

    @Column(nullable = false)
    private Integer quantityAfter;

    private String reference;

    @Column(name = "inventory_lot_id")
    private Long inventoryLotId;

    @Column(name = "inventory_lot_batch", length = 64)
    private String inventoryLotBatch;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
