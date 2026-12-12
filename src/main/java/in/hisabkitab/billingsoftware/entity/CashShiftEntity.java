package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "tbl_cash_shifts", indexes = {
        @Index(name = "idx_cash_shifts_store_opened", columnList = "store_id, opened_at")
})
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CashShiftEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shift_id", nullable = false, unique = true, length = 64)
    private String shiftId;

    @Column(name = "store_id", nullable = false, length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    @Column(name = "cashier_email", nullable = false, length = 190)
    private String cashierEmail;

    @Column(name = "cashier_name", length = 120)
    private String cashierName;

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String status = "OPEN";

    @Column(name = "opening_cash", nullable = false)
    @Builder.Default
    private Double openingCash = 0.0;

    @Column(name = "expected_cash")
    private Double expectedCash;

    @Column(name = "actual_cash")
    private Double actualCash;

    private Double variance;

    @Column(name = "cash_sales", nullable = false)
    @Builder.Default
    private Double cashSales = 0.0;

    @Column(name = "upi_sales", nullable = false)
    @Builder.Default
    private Double upiSales = 0.0;

    @Column(name = "cash_refunds", nullable = false)
    @Builder.Default
    private Double cashRefunds = 0.0;

    @Column(name = "order_count", nullable = false)
    @Builder.Default
    private Integer orderCount = 0;

    @Column(length = 500)
    private String notes;

    @Column(name = "ai_watchdog_note", length = 500)
    private String aiWatchdogNote;

    @Column(name = "opened_at", nullable = false)
    private LocalDateTime openedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @PrePersist
    protected void onCreate() {
        if (this.shiftId == null || this.shiftId.isBlank()) {
            this.shiftId = "SHF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        }
        if (this.storeId == null || this.storeId.isBlank()) {
            this.storeId = StoreContext.getStoreId();
        }
        if (this.openedAt == null) {
            this.openedAt = LocalDateTime.now();
        }
    }
}
