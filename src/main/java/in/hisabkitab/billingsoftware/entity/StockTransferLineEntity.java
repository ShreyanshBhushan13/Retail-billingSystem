package in.hisabkitab.billingsoftware.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "tbl_stock_transfer_lines", indexes = {
        @Index(name = "idx_transfer_line_parent", columnList = "transfer_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockTransferLineEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_item_id", nullable = false, length = 64)
    private String sourceItemId;

    @Column(name = "source_item_name", nullable = false, length = 190)
    private String sourceItemName;

    @Column(length = 120)
    private String sku;

    @Column(name = "requested_quantity", nullable = false)
    private Integer requestedQuantity;

    @Column(name = "destination_item_id", length = 64)
    private String destinationItemId;

    @Column(name = "dispatched_quantity", nullable = false)
    @Builder.Default
    private Integer dispatchedQuantity = 0;

    @Column(name = "received_quantity", nullable = false)
    @Builder.Default
    private Integer receivedQuantity = 0;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "transfer_line_id", nullable = false)
    @Builder.Default
    @JsonIgnore
    private java.util.List<StockTransferLotEntity> lots = new java.util.ArrayList<>();
}
