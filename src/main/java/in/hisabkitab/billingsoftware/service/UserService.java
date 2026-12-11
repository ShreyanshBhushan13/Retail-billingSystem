package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.io.SignUpRequest;

import java.util.List;

public interface UserService {
    UserResponse signUp(SignUpRequest request);
    UserResponse createCashier(SignUpRequest request);
    String getUserRole(String email);
    String getUserStoreId(String email);
    List<UserResponse> readUsers();
    UserResponse updateUserRole(String id, String role);
    UserResponse updateUserAccess(String id, boolean approved);
    UserResponse resetUserPassword(String id, String newPassword);
    void changeOwnPassword(String loginId, String currentPassword, String newPassword);
    String resetAdminPasswordWithRecoveryCode(String email, String recoveryCode, String newPassword);
    String regenerateStoreRecoveryCode();
    void deleteUser(String id);
}
