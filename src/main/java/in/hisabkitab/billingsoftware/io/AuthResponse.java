package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class AuthResponse {
    private String email;
    private String token;
    private String role;
    private String storeId;
    private String storeCode;
    private String shopName;
    private String shopType;

    public AuthResponse(String email, String token, String role) {
        this(email, token, role, null, null, null, null);
    }
}
