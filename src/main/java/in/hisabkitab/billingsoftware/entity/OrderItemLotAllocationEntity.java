package in.hisabkitab.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "tbl_order_item_lot_allocations", indexes = {
        @Index(name = "idx_order_lot_allocation_order_item", columnList = "order_item_id")
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderItemLotAllocationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "inventory_lot_id", nullable = false)
    private Long inventoryLotId;

    @Column(nullable = false)
    private Integer quantity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_item_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private OrderItemEntity orderItem;
}
