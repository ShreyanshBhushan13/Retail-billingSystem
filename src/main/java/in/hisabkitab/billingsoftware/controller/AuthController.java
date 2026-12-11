package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.AuthRequest;
import in.hisabkitab.billingsoftware.io.AuthResponse;
import in.hisabkitab.billingsoftware.io.SignUpRequest;
import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import in.hisabkitab.billingsoftware.service.UserService;
import in.hisabkitab.billingsoftware.service.impl.AppUserDetailsService;
import in.hisabkitab.billingsoftware.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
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
    private final AuthenticationManager authenticationManager;
    private final AppUserDetailsService appUserDetailsService;
    private final UserService userService;
    private final StoreSettingsService storeSettingsService;
    private final AuditLogService auditLogService;
    private final JwtUtil jwtUtil;


    @PostMapping("/login")
    public AuthResponse login(@RequestBody AuthRequest request) throws Exception {

        authenticate(request.getEmail(), request.getPassword());

        final UserDetails userDetails =
                appUserDetailsService.loadUserByUsername(request.getEmail());

        final String storeId = userService.getUserStoreId(userDetails.getUsername());
        final String jwtToken = jwtUtil.generateToken(userDetails, storeId);
        final String role = userService.getUserRole(userDetails.getUsername());
        final StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
        if ("ROLE_USER".equals(role)) {
            try {
                auditLogService.logForStoreActor(storeId, "CASHIER_LOGIN", "USER", userDetails.getUsername(),
                        "Cashier signed in", userDetails.getUsername());
            } catch (RuntimeException auditFailure) {
                log.warn("Could not record cashier login audit event for store {}", storeId, auditFailure);
            }
        }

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
        return userService.signUp(request);
    }

    @PostMapping("/auth/register-store")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse registerStore(@RequestBody SignUpRequest request) {
        request.setCreateNewStore(true);
        return userService.signUp(request);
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

    private void authenticate(String email, String password) {
        try{
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(email,password));
        } catch (DisabledException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Account is not active. Ask your administrator to grant access.");
        } catch (BadCredentialsException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Email/User ID or password is incorrect");
        }
    }

}
