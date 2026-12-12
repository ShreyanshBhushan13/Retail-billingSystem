package in.hisabkitab.billingsoftware.io;

import lombok.Data;

@Data
public class SignUpRequest {
    private String name;
    private String email;
    private String password;
    private String verificationCode;

    // Multi-store onboarding fields (all optional for legacy signups)
    private Boolean createNewStore;
    private String storeCode;
    private String shopName;
    private String shopType;
    private String storeEmail;
    private String storePhone;
    private String address;
    private String gstin;
    private String upiVpa;
    private String receiptFooter;
    private Boolean seedStarterCategories;
}
