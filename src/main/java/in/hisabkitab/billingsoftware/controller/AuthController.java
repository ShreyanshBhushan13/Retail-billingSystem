package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.AuthRequest;
import in.hisabkitab.billingsoftware.io.AuthResponse;
import in.hisabkitab.billingsoftware.io.SignUpRequest;
import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.io.GoogleCredentialRequest;
import in.hisabkitab.billingsoftware.io.GoogleAuthResponse;
import in.hisabkitab.billingsoftware.service.GoogleIdentityService;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import in.hisabkitab.billingsoftware.service.UserService;
import in.hisabkitab.billingsoftware.service.impl.AccountActivityEmailService;
import in.hisabkitab.billingsoftware.service.impl.AppUserDetailsService;
import in.hisabkitab.billingsoftware.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;


@RestController
@RequiredArgsConstructor
@Slf4j
public class AuthController {
    private final AppUserDetailsService appUserDetailsService;
    private final UserService userService;
    private final StoreSettingsService storeSettingsService;
    private final AuditLogService auditLogService;
    private final JwtUtil jwtUtil;
    private final GoogleIdentityService googleIdentityService;
    private final AccountActivityEmailService accountActivityEmailService;
    private final PasswordEncoder passwordEncoder;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private in.hisabkitab.billingsoftware.service.StoreEventStreamService storeEventStreamService;


    @PostMapping("/login")
    public AuthResponse login(@RequestBody AuthRequest request) throws Exception {
        String loginId = request.getEmail() == null ? "" : request.getEmail().trim();
        String storeId = (request.getStoreCode() == null || request.getStoreCode().isBlank())
                ? null : storeSettingsService.resolveStoreIdByCodeOrId(request.getStoreCode());
        if (storeId == null) {
            try {
                storeId = appUserDetailsService.findStoreIdForCredentials(loginId, request.getPassword(), passwordEncoder);
            } catch (IllegalStateException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
            } catch (UsernameNotFoundException exception) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email/User ID or password is incorrect");
            }
        }
        UserDetails userDetails;
        try {
            userDetails = appUserDetailsService.loadUserByUsernameAndStoreId(loginId, storeId);
        } catch (UsernameNotFoundException exception) {
            if (exception.getMessage() != null && exception.getMessage().contains("store code")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email/User ID or password is incorrect");
        }
        if (!userDetails.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Account is not active. Ask your administrator to grant access.");
        }
        if (request.getPassword() == null || !passwordEncoder.matches(request.getPassword(), userDetails.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email/User ID or password is incorrect");
        }
        storeId = appUserDetailsService.loadStoreIdForAccount(loginId, storeId);
        final String role = appUserDetailsService.loadRole(loginId, storeId);
        final String jwtToken = jwtUtil.generateToken(userDetails, storeId,
                appUserDetailsService.loadAuthVersion(loginId, storeId));
        final StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
        if ("ROLE_USER".equals(role)) {
            try {
                auditLogService.logForStoreActor(storeId, "CASHIER_LOGIN", "USER", userDetails.getUsername(),
                        "Cashier signed in", userDetails.getUsername());
                if (storeEventStreamService != null) {
                    storeEventStreamService.publish(storeId, "CASHIER_LOGIN",
                            java.util.Map.of("email", userDetails.getUsername(), "timestamp", java.time.Instant.now().toString()));
                }
            } catch (RuntimeException auditFailure) {
                log.warn("Could not record cashier login audit event for store {}", storeId, auditFailure);
            }
        }
        accountActivityEmailService.sendSignInAlert(userDetails.getUsername(), store.getShopName(), role);

        return new AuthResponse(
                userDetails.getUsername(),
                jwtToken,
                role,
                storeId,
                store.getStoreCode(),
                store.getShopName(),
                store.getShopType()
        );
    }

    @PostMapping("/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse signUp(@RequestBody SignUpRequest request) {
        throw new ResponseStatusException(HttpStatus.GONE,
                "Store administrators now register and sign in with Google");
    }

    @PostMapping("/auth/register-store")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse registerStore(@RequestBody SignUpRequest request) {
        throw new ResponseStatusException(HttpStatus.GONE,
                "Store administrators now register and sign in with Google");
    }

    @PostMapping("/auth/signup/email-otp")
    public Map<String, String> requestStoreSignupOtp(@RequestBody Map<String, String> body) {
        userService.requestStoreSignupOtp(body == null ? null : body.get("email"));
        return Map.of("message", "A verification code has been sent to the email address.");
    }

    @PostMapping("/auth/signup/email")
    @ResponseStatus(HttpStatus.CREATED)
    public GoogleAuthResponse registerStoreWithEmail(@RequestBody SignUpRequest request) {
        UserResponse account = userService.registerStoreWithEmail(request);
        accountActivityEmailService.sendRegistrationAlert(account);
        return new GoogleAuthResponse(issueAuthResponse(account.getEmail()), account.getRecoveryCode());
    }

    @PostMapping("/auth/google")
    public AuthResponse googleLogin(@RequestBody GoogleCredentialRequest request) {
        GoogleIdentityService.GoogleIdentity identity = verifyGoogleCredential(request);
        UserResponse account = userService.googleAdminAccount(identity.email());
        accountActivityEmailService.sendSignInAlert(account.getEmail(), account.getShopName(), account.getRole());
        return issueAuthResponse(account.getEmail());
    }

    @PostMapping("/auth/google/register-store")
    @ResponseStatus(HttpStatus.CREATED)
    public GoogleAuthResponse googleRegisterStore(@RequestBody GoogleCredentialRequest request) {
        GoogleIdentityService.GoogleIdentity identity = verifyGoogleCredential(request);
        UserResponse account = userService.registerGoogleStore(identity.email(), identity.name());
        accountActivityEmailService.sendRegistrationAlert(account);
        return new GoogleAuthResponse(issueAuthResponse(account.getEmail()), account.getRecoveryCode());
    }

    @PostMapping("/auth/password-reset/request")
    public Map<String, String> requestCashierPasswordReset(@RequestBody Map<String, String> body) {
        userService.requestAppPasswordReset(body == null ? null : body.get("email"));
        return Map.of("message", "A verification code has been sent to the registered email address.");
    }

    @PostMapping("/auth/password-reset/confirm")
    public Map<String, String> confirmCashierPasswordReset(@RequestBody Map<String, String> body) {
        if (body == null) throw new BusinessException("Email, code, and new password are required");
        userService.resetAppPasswordWithOtp(body.get("email"), body.get("code"), body.get("newPassword"));
        return Map.of("message", "Password updated. Sign in with your new app password.");
    }

    private GoogleIdentityService.GoogleIdentity verifyGoogleCredential(GoogleCredentialRequest request) {
        try {
            return googleIdentityService.verify(request == null ? null : request.getCredential());
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, exception.getMessage());
        }
    }

    private AuthResponse issueAuthResponse(String email) {
        UserDetails userDetails = appUserDetailsService.loadUserByUsername(email);
        String storeId = userService.getUserStoreId(email);
        StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
        return new AuthResponse(email, jwtUtil.generateToken(userDetails, storeId, userService.getAuthVersion(email)),
                userService.getUserRole(email), storeId, store.getStoreCode(), store.getShopName(), store.getShopType());
    }

    @PostMapping("/auth/recovery-reset")
    public Map<String, String> resetAdminPassword(@RequestBody Map<String, String> body) {
        if (body == null) {
            throw new BusinessException("Recovery details are required");
        }
        String nextRecoveryCode = userService.resetAdminPasswordWithRecoveryCode(
                body.get("email"), body.get("recoveryCode"), body.get("newPassword"));
        return Map.of("recoveryCode", nextRecoveryCode);
    }

}
