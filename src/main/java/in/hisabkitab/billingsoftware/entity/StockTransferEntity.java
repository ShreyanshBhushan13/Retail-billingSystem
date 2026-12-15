package in.hisabkitab.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tbl_stock_transfers", indexes = {
        @Index(name = "idx_transfer_source_status", columnList = "source_store_id, status"),
        @Index(name = "idx_transfer_destination_status", columnList = "destination_store_id, status")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockTransferEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_number", nullable = false, unique = true, length = 40)
    private String transferNumber;

    @Column(name = "source_store_id", nullable = false, length = 64)
    private String sourceStoreId;

    @Column(name = "destination_store_id", nullable = false, length = 64)
    private String destinationStoreId;

    @Column(name = "source_store_code", nullable = false, length = 32)
    private String sourceStoreCode;

    @Column(name = "source_shop_name", nullable = false, length = 120)
    private String sourceShopName;

    @Column(name = "destination_store_code", nullable = false, length = 32)
    private String destinationStoreCode;

    @Column(name = "destination_shop_name", nullable = false, length = 120)
    private String destinationShopName;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "requested_by", length = 190)
    private String requestedBy;

    @Column(name = "approved_by", length = 190)
    private String approvedBy;

    @Column(name = "dispatched_by", length = 190)
    private String dispatchedBy;

    @Column(name = "last_received_by", length = 190)
    private String lastReceivedBy;

    @Column(length = 500)
    private String notes;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "transfer_id", nullable = false)
    @Builder.Default
    private List<StockTransferLineEntity> lines = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Timestamp createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;
}
