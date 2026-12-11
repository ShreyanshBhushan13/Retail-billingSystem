package in.hisabkitab.billingsoftware.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;
import java.time.LocalDate;

@Entity
@Table(name = "tbl_store_settings")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class StoreSettingsEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", unique = true, length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;

    @Column(name = "store_code", unique = true, length = 32)
    @Builder.Default
    private String storeCode = StoreContext.DEFAULT_STORE_CODE;

    @Column(name = "shop_type", length = 40)
    @Builder.Default
    private String shopType = StoreContext.DEFAULT_SHOP_TYPE;

    @Builder.Default
    private String shopName = "Retail POS Store";

    @Builder.Default
    private String tagline = "Smart Billing & Inventory";

    private String gstin;
    private String phone;
    @Column(length = 190)
    private String email;
    private String address;

    @Builder.Default
    private String upiVpa = "retailpos@upi";

    @Builder.Default
    private String receiptFooter = "Thank you for shopping with us!";

    @Builder.Default
    private Boolean loyaltyEnabled = true;

    @Builder.Default
    private Double loyaltyEarnPercent = 1.0;

    @Builder.Default
    private Double loyaltyPointValue = 1.0;

    @Builder.Default
    private Double loyaltyMinOrderAmount = 0.0;

    private LocalDate loyaltyValidUntil;

    private String logoUrl;

    @JsonIgnore
    @Column(name = "recovery_code_hash")
    private String recoveryCodeHash;

    @Transient
    public boolean isRecoveryCodeConfigured() {
        return recoveryCodeHash != null && !recoveryCodeHash.isBlank();
    }

    @UpdateTimestamp
    private Timestamp updatedAt;
}
