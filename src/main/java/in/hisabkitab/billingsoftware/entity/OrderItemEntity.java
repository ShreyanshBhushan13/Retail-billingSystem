package in.hisabkitab.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "tbl_order_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItemEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String itemId;
    private String name;
    private String hsnCode;
    private Double price;
    private Double lineDiscountAmount;
    private Integer quantity;
    private Double gstRate;
    private Double taxAmount;
    private String unitLabel;
    private Integer packMultiplier;
}
