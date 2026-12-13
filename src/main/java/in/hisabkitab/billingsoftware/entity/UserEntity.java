package in.hisabkitab.billingsoftware.entity;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.sql.Timestamp;

@Entity
@Table(name = "tbl_users", indexes = {
        @Index(name = "idx_users_store", columnList = "store_id")
})
@Builder
@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(unique = true)
    private String userId;
    @Column(name = "store_id", length = 64)
    @Builder.Default
    private String storeId = StoreContext.DEFAULT_STORE_ID;
    private String email;
    private String password;
    private String role;
    private String name;
    private String profileImageUrl;
    @Builder.Default
    private Boolean accessApproved = false;
    @Builder.Default
    private Boolean initialAdmin = false;
    @Builder.Default
    @Column(name = "auth_version", nullable = false, columnDefinition = "INT DEFAULT 0")
    private Integer authVersion = 0;
    @CreationTimestamp
    @Column(updatable = false)
    private Timestamp createdAt;
    @UpdateTimestamp
    private Timestamp updatedAt;

}
