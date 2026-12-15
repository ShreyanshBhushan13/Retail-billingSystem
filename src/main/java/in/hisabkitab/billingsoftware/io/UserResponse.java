package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.sql.Timestamp;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserResponse {
    private String userId;
    private String name;
    private String email;
    private Timestamp createdAt;
    private Timestamp updatedAt;
    private String role;
    private boolean accessApproved;
    private String storeId;
    private String storeCode;
    private String shopName;
    private String shopType;
    private String recoveryCode;
    private boolean existingAccount;
}
