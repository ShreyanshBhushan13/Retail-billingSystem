package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@Table(name = "tbl_items", uniqueConstraints = {
        @UniqueConstraint(name = "uk_item_store_sku", columnNames = {"store_id", "sku"})
}, indexes = {
        @Index(name = "idx_items_store", columnList = "store_id")
})
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ItemEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "item_id", unique = true)
    private String itemId;

    @Column(name = "store_id", length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    private String name;
    private BigDecimal price;
    private BigDecimal purchaseCost;
    private String description;

    private String sku;

    @Column(name = "hsn_code", length = 16)
    private String hsnCode;

    @Column(name = "batch_number", length = 64)
    private String batchNumber;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "base_unit", length = 24)
    @Builder.Default
    private String baseUnit = "pcs";

    @Column(name = "pack_unit", length = 24)
    private String packUnit;

    @Column(name = "units_per_pack")
    @Builder.Default
    private Integer unitsPerPack = 1;

    @Builder.Default
    private Integer stockQuantity = 0;

    @Builder.Default
    private Integer lowStockThreshold = 5;

    @Builder.Default
    private Double gstRate = 5.0;

    @CreationTimestamp
    @Column(updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    private Timestamp updatedAt;

    private String imgUrl;

    @Builder.Default
    private Boolean archived = false;

    @Builder.Default
    private Boolean archivedByCategory = false;

    @ManyToOne
    @JoinColumn(name = "category_id", nullable = false)
    @OnDelete(action = OnDeleteAction.RESTRICT)
    private CategoryEntity category;
}
