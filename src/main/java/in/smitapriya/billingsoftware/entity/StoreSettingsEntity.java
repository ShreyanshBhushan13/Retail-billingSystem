package in.smitapriya.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "tbl_store_settings")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class StoreSettingsEntity {
    @Id
    private Long id;

    @Builder.Default
    private String shopName = "Retail POS Store";

    @Builder.Default
    private String tagline = "Smart Billing & Inventory";

    private String gstin;
    private String phone;
    private String address;

    @Builder.Default
    private String upiVpa = "retailpos@upi";

    @Builder.Default
    private String receiptFooter = "Thank you for shopping with us!";

    private String logoUrl;

    @UpdateTimestamp
    private Timestamp updatedAt;
}
