package in.hisabkitab.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "tbl_stock_transfer_lots", indexes = {
        @Index(name = "idx_transfer_lot_line", columnList = "transfer_line_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockTransferLotEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_number", length = 64)
    private String batchNumber;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "unit_cost", precision = 12, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "dispatched_quantity", nullable = false)
    private Integer dispatchedQuantity;

    @Column(name = "received_quantity", nullable = false)
    @Builder.Default
    private Integer receivedQuantity = 0;
}
