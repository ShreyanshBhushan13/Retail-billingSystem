package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.io.SignUpRequest;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface UserService {
    UserResponse signUp(SignUpRequest request);
    UserResponse registerGoogleStore(String email, String name);
    UserResponse googleAdminAccount(String email);
    int getAuthVersion(String email);
    void requestAppPasswordReset(String email);
    void resetAppPasswordWithOtp(String email, String code, String newPassword);
    void requestCashierEmailVerification(String email);
    UserResponse createCashier(SignUpRequest request);
    void requestStoreSignupOtp(String email);
    UserResponse registerStoreWithEmail(SignUpRequest request);
    String getUserRole(String email);
    String getUserStoreId(String email);
    List<UserResponse> readUsers();
    UserResponse updateUserRole(String id, String role);
    UserResponse updateUserAccess(String id, boolean approved);
    UserResponse resetUserPassword(String id, String newPassword);
    void changeOwnPassword(String loginId, String currentPassword, String newPassword);
    Map<String, Object> getMyProfile(String loginId);
    Map<String, Object> updateMyProfileImage(String loginId, MultipartFile file);
    Map<String, Object> removeMyProfileImage(String loginId);
    String resetAdminPasswordWithRecoveryCode(String email, String recoveryCode, String newPassword);
    String regenerateStoreRecoveryCode();
    void requestUserDeletionOtp(String id, String adminLoginId);
    void deleteUser(String id, String adminLoginId, String code);
}
