package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.SignUpRequest;
import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.repository.CategoryRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import in.hisabkitab.billingsoftware.service.UserService;
import in.hisabkitab.billingsoftware.service.impl.EmailOtpService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class UserServiceImpl implements UserService {
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserRepository userRepository;
    private final CategoryRepository categoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;
    private final StoreSettingsService storeSettingsService;
    private final EmailOtpService emailOtpService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Override
    @Transactional
    public UserResponse signUp(SignUpRequest request) {
        String email = normalizeEmail(request.getEmail());
        String cleanName = normalizeName(request.getName());
        validatePassword(request.getPassword());

        boolean creatingStore = Boolean.TRUE.equals(request.getCreateNewStore())
                || (request.getShopName() != null && !request.getShopName().isBlank()
                    && (request.getStoreCode() == null || request.getStoreCode().isBlank()));

        if (creatingStore) {
            String effectiveShopName = (request.getShopName() != null && !request.getShopName().isBlank())
                    ? request.getShopName().trim()
                    : cleanName + "'s Store";
            StoreSettingsEntity store = storeSettingsService.createStore(
                    effectiveShopName,
                    request.getShopType(),
                    request.getStoreEmail() != null && !request.getStoreEmail().isBlank()
                            ? request.getStoreEmail() : email,
                    request.getStorePhone(),
                    request.getAddress(),
                    request.getGstin(),
                    request.getUpiVpa(),
                    request.getReceiptFooter()
            );

            if (!Boolean.FALSE.equals(request.getSeedStarterCategories())) {
                seedStarterCategoriesForShopType(store.getStoreId(), store.getShopType());
            }

            UserEntity admin = UserEntity.builder()
                    .userId(UUID.randomUUID().toString())
                    .storeId(store.getStoreId())
                    .email(email)
                    .name(cleanName)
                    .password(passwordEncoder.encode(request.getPassword()))
                    .role("ROLE_ADMIN")
                    .accessApproved(true)
                    .initialAdmin(true)
                    .build();
            admin = userRepository.save(admin);
            String rawRecoveryCode = generateRecoveryCode();
            storeSettingsService.saveRecoveryCodeHash(store.getStoreId(), passwordEncoder.encode(rawRecoveryCode));
            auditLogService.logForStore(store.getStoreId(), "REGISTER_STORE", "STORE", store.getStoreId(),
                    "Registered " + store.getShopType() + " store '" + store.getShopName()
                            + "' (" + store.getStoreCode() + ") with admin " + email);
            UserResponse response = convertToResponse(admin, store);
            response.setRecoveryCode(rawRecoveryCode);
            return response;
        }

        String targetStoreId = (request.getStoreCode() != null && !request.getStoreCode().isBlank())
                ? storeSettingsService.resolveStoreIdByCodeOrId(request.getStoreCode())
                : StoreContext.DEFAULT_STORE_ID;
        if (userRepository.findByEmailIgnoreCaseAndStoreId(email, targetStoreId).isPresent()) {
            throw new BusinessException("This email already has an account in this store");
        }
        StoreSettingsEntity targetStore = storeSettingsService.getSettingsForStore(targetStoreId);

        boolean hasActiveAdmin = userRepository.countByStoreIdAndRoleAndAccessApprovedTrue(targetStoreId, "ROLE_ADMIN") > 0;
        String role = hasActiveAdmin ? "ROLE_USER" : "ROLE_ADMIN";
        UserEntity user = UserEntity.builder()
                .userId(UUID.randomUUID().toString())
                .storeId(targetStoreId)
                .email(email)
                .name(cleanName)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(role)
                .accessApproved(!hasActiveAdmin)
                .initialAdmin(!hasActiveAdmin)
                .build();
        user = userRepository.save(user);
        auditLogService.logForStore(targetStoreId, hasActiveAdmin ? "SIGN_UP_PENDING" : "SIGN_UP_FIRST_ADMIN",
                "USER", user.getUserId(), "Created " + role + " account for " + email);
        return convertToResponse(user, targetStore);
    }

    @Override
    @Transactional
    public UserResponse registerGoogleStore(String email, String name) {
        SignUpRequest request = new SignUpRequest();
        request.setEmail(email);
        request.setName(name);
        request.setPassword(UUID.randomUUID().toString() + "Aa9!");
        request.setCreateNewStore(true);
        request.setSeedStarterCategories(true);
        UserResponse response = signUp(request);
        return response;
    }

    @Override
    @Transactional
    public UserResponse googleAdminAccount(String email) {
        UserEntity user = userRepository.findAllByEmailIgnoreCase(normalizeEmail(email)).stream()
                .filter(account -> "ROLE_ADMIN".equals(account.getRole())
                        && Boolean.TRUE.equals(account.getAccessApproved()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("No owner account is registered for this Google email"));
        if (!"ROLE_ADMIN".equals(user.getRole()) || !Boolean.TRUE.equals(user.getAccessApproved())) {
            throw new BusinessException("This Google account is not an active store administrator");
        }
        return convertToResponse(user);
    }

    @Override
    @Transactional(readOnly = true)
    public int getAuthVersion(String email) {
        Integer version = findUser(email).getAuthVersion();
        return version == null ? 0 : version;
    }

    @Override
    public void requestAppPasswordReset(String identifier) {
        UserEntity user = findByLoginIdentifier(identifier)
                .orElseThrow(() -> new BusinessException(
                        "No account found for this email or user ID. Register your store or check the entered address."));
        if (!"ROLE_USER".equals(user.getRole()) && !"ROLE_ADMIN".equals(user.getRole())) {
            throw new BusinessException("Password recovery is not available for this account.");
        }
        if (!Boolean.TRUE.equals(user.getAccessApproved())) {
            throw new BusinessException("This account is inactive. Contact your store administrator.");
        }
        emailOtpService.send(normalizeEmail(user.getEmail()), "RESET_PASSWORD");
    }

    @Override
    @Transactional
    public void resetAppPasswordWithOtp(String identifier, String code, String newPassword) {
        UserEntity user = findByLoginIdentifier(identifier)
                .filter(found -> ("ROLE_USER".equals(found.getRole()) || "ROLE_ADMIN".equals(found.getRole()))
                        && Boolean.TRUE.equals(found.getAccessApproved()))
                .orElseThrow(() -> new BusinessException("The code is invalid or has expired"));
        validatePassword(newPassword);
        emailOtpService.verify(normalizeEmail(user.getEmail()), "RESET_PASSWORD", code);
        List<UserEntity> accounts = identifier != null && identifier.contains("@")
                ? userRepository.findAllByEmailIgnoreCase(normalizeEmail(identifier)) : List.of(user);
        for (UserEntity account : accounts) {
            account.setPassword(passwordEncoder.encode(newPassword));
            account.setAuthVersion((account.getAuthVersion() == null ? 0 : account.getAuthVersion()) + 1);
            userRepository.save(account);
            auditLogService.logForStore(account.getStoreId(), "APP_PASSWORD_RESET", "USER", account.getUserId(),
                    "Account password reset using email verification");
        }
    }

    private Optional<UserEntity> findByLoginIdentifier(String identifier) {
        if (!StringUtils.hasText(identifier)) {
            return Optional.empty();
        }
        String value = identifier.trim();
        if (value.contains("@")) {
            value = normalizeEmail(value);
        }
        String loginIdentifier = value;
        List<UserEntity> emailMatches = userRepository.findAllByEmailIgnoreCase(loginIdentifier);
        if (!emailMatches.isEmpty()) return Optional.of(emailMatches.get(0));
        return userRepository.findByUserId(loginIdentifier);
    }

    @Override
    public void requestCashierEmailVerification(String email) {
        String normalizedEmail = normalizeEmail(email);
        validateGmailAddress(normalizedEmail);
        if (userRepository.findByEmailIgnoreCaseAndStoreId(normalizedEmail, StoreContext.getStoreId()).isPresent()) {
            throw new BusinessException("This email already has access to this store");
        }
        emailOtpService.send(normalizedEmail, "CREATE_CASHIER");
    }

    @Override
    @Transactional
    public UserResponse createCashier(SignUpRequest request) {
        String email = normalizeEmail(request.getEmail());
        validateGmailAddress(email);
        String storeId = StoreContext.getStoreId();
        Optional<UserEntity> existingMembership = userRepository.findByEmailIgnoreCaseAndStoreId(email, storeId);
        if (existingMembership.isPresent()) {
            throw new BusinessException("This email already has access to this store");
        }
        List<UserEntity> existingAccounts = userRepository.findAllByEmailIgnoreCase(email);
        UserEntity existingAccount = existingAccounts.isEmpty() ? null : existingAccounts.get(0);
        validatePassword(request.getPassword());
        emailOtpService.verify(email, "CREATE_CASHIER", request.getVerificationCode());
        UserEntity user = UserEntity.builder()
                .userId(UUID.randomUUID().toString())
                .storeId(storeId)
                .email(email)
                .name(normalizeName(request.getName()))
                .password(passwordEncoder.encode(request.getPassword()))
                .role("ROLE_USER")
                .accessApproved(true)
                .initialAdmin(false)
                .build();
        user = userRepository.save(user);
        auditLogService.logForStore(storeId, "CREATE_CASHIER", "USER", user.getUserId(),
                "Created cashier account for " + email);
        UserResponse response = convertToResponse(user);
        response.setExistingAccount(existingAccount != null);
        return response;
    }

    @Override
    public void requestStoreSignupOtp(String email) {
        String normalizedEmail = normalizeEmail(email);
        validateEmailAddress(normalizedEmail);
        emailOtpService.send(normalizedEmail, "REGISTER_STORE");
    }

    @Override
    @Transactional
    public UserResponse registerStoreWithEmail(SignUpRequest request) {
        if (request == null) throw new BusinessException("Registration details are required");
        String email = normalizeEmail(request.getEmail());
        validateEmailAddress(email);
        emailOtpService.verify(email, "REGISTER_STORE", request.getVerificationCode());
        request.setCreateNewStore(true);
        return signUp(request);
    }

    private void validateEmailAddress(String email) {
        if (email == null || email.length() > 254 || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessException("Enter a valid email address");
        }
    }

    private void validateGmailAddress(String email) {
        if (email == null || !email.matches("^[a-z0-9]+(?:\\.[a-z0-9]+)*(?:\\+[a-z0-9]+)?@gmail\\.com$")) {
            throw new BusinessException("Enter a valid Gmail address");
        }
    }

    private void seedStarterCategoriesForShopType(String storeId, String shopType) {
        record SeedCat(String name, String desc, String color) {}
        List<SeedCat> cats = switch (shopType) {
            case "GROCERY" -> List.of(
                    new SeedCat("Staples & Grains", "Rice, flour, pulses and cooking oils", "#198754"),
                    new SeedCat("Beverages", "Tea, coffee, juices and soft drinks", "#0d6efd"),
                    new SeedCat("Snacks & Dairy", "Biscuits, chips, milk and dairy products", "#fd7e14")
            );
            case "PHARMACY" -> List.of(
                    new SeedCat("Medicines", "Prescription and OTC medicines", "#0d6efd"),
                    new SeedCat("Personal Care", "Hygiene, skincare and wellness items", "#198754"),
                    new SeedCat("Supplements", "Vitamins, nutrition and first aid", "#6f42c1")
            );
            case "ELECTRONICS" -> List.of(
                    new SeedCat("Appliances", "Home and kitchen appliances", "#0d6efd"),
                    new SeedCat("Mobile & Audio", "Phones, chargers and headphones", "#6f42c1"),
                    new SeedCat("Accessories", "Cables, adapters and batteries", "#fd7e14")
            );
            case "RESTAURANT" -> List.of(
                    new SeedCat("Meals & Combos", "Main dishes and meal combos", "#dc3545"),
                    new SeedCat("Beverages", "Hot and cold beverages", "#0d6efd"),
                    new SeedCat("Desserts & Sides", "Quick bites, sides and sweets", "#fd7e14")
            );
            case "APPAREL" -> List.of(
                    new SeedCat("Men's Wear", "Shirts, trousers and casual wear", "#0d6efd"),
                    new SeedCat("Women's Wear", "Ethnic, western and casual wear", "#d63384"),
                    new SeedCat("Kids & Accessories", "Kids wear, belts and bags", "#fd7e14")
            );
            case "BAKERY" -> List.of(
                    new SeedCat("Cakes & Pastries", "Fresh cakes, pastries and desserts", "#d63384"),
                    new SeedCat("Breads & Buns", "Daily breads, loaves and buns", "#fd7e14"),
                    new SeedCat("Savories & Drinks", "Puffs, snacks and coffee", "#198754")
            );
            case "HARDWARE" -> List.of(
                    new SeedCat("Hand & Power Tools", "Wrenches, drills and workshop tools", "#fd7e14"),
                    new SeedCat("Electrical & Plumbing", "Wires, switches, pipes and fittings", "#0d6efd"),
                    new SeedCat("Paints & Fasteners", "Paints, screws, nails and adhesives", "#198754")
            );
            default -> List.of(
                    new SeedCat("Popular Items", "Top moving everyday items", "#0d6efd"),
                    new SeedCat("Snacks & Drinks", "Packaged snacks and refreshments", "#198754")
            );
        };
        for (SeedCat c : cats) {
            categoryRepository.save(CategoryEntity.builder()
                    .categoryId(UUID.randomUUID().toString())
                    .storeId(storeId)
                    .name(c.name())
                    .description(c.desc())
                    .bgColor(c.color())
                    .imgUrl("")
                    .build());
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_PASSWORD_LENGTH || password.length() > 64
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("Password must be between 8 and 64 characters");
        }
        boolean hasUppercase = password.codePoints().anyMatch(Character::isUpperCase);
        boolean hasLowercase = password.codePoints().anyMatch(Character::isLowerCase);
        boolean hasNumber = password.codePoints().anyMatch(Character::isDigit);
        boolean hasSymbol = password.codePoints().anyMatch(codePoint ->
                !Character.isLetterOrDigit(codePoint) && !Character.isWhitespace(codePoint));
        if (!hasUppercase || !hasLowercase || !hasNumber || !hasSymbol) {
            throw new BusinessException("Password must include uppercase and lowercase letters, a number, and a symbol");
        }
    }

    private String normalizeName(String name) {
        if (name == null || name.isBlank()) {
            throw new BusinessException("Name is required");
        }
        String normalized = name.trim();
        if (normalized.length() < 2 || normalized.length() > 100
                || normalized.codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessException("Name must be 2 to 100 characters");
        }
        return normalized;
    }

    private String normalizeEmail(String email) {
        if (email == null) {
            throw new BusinessException("Enter a valid email address");
        }
        String normalized = email.trim().toLowerCase();
        String emailPattern = "^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
                + "@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
                + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$";
        if (normalized.length() > 190 || !normalized.matches(emailPattern)) {
            throw new BusinessException("Enter a valid email address");
        }
        return normalized;
    }

    private String normalizeRole(String role) {
        String normalized = (role == null || role.isBlank()) ? "ROLE_USER" : role.trim().toUpperCase();
        if (!normalized.startsWith("ROLE_")) normalized = "ROLE_" + normalized;
        if (!"ROLE_ADMIN".equals(normalized) && !"ROLE_USER".equals(normalized)) {
            throw new BusinessException("Role must be ROLE_USER or ROLE_ADMIN");
        }
        return normalized;
    }

    private UserResponse convertToResponse(UserEntity user) {
        StoreSettingsEntity store = storeSettingsService.getSettingsForStore(user.getStoreId());
        return convertToResponse(user, store);
    }

    private UserResponse convertToResponse(UserEntity user, StoreSettingsEntity store) {
        return UserResponse.builder()
                .name(user.getName())
                .email(user.getEmail())
                .userId(user.getUserId())
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .role(user.getRole())
                .accessApproved(Boolean.TRUE.equals(user.getAccessApproved()))
                .storeId(user.getStoreId())
                .storeCode(store != null ? store.getStoreCode() : null)
                .shopName(store != null ? store.getShopName() : null)
                .shopType(store != null ? store.getShopType() : null)
                .build();
    }

    @Override
    public String getUserRole(String loginId) {
        UserEntity user = findUser(loginId);
        return user.getRole();
    }

    @Override
    public String getUserStoreId(String loginId) {
        UserEntity user = findUser(loginId);
        return (user.getStoreId() == null || user.getStoreId().isBlank())
                ? StoreContext.DEFAULT_STORE_ID : user.getStoreId();
    }

    private UserEntity findUser(String loginId) {
        String activeStoreId = StoreContext.getActiveStoreId();
        if (activeStoreId != null && !activeStoreId.isBlank()) {
            return userRepository.findByEmailIgnoreCaseAndStoreId(loginId, activeStoreId)
                    .or(() -> userRepository.findByUserIdAndStoreId(loginId, activeStoreId))
                    .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        }
        List<UserEntity> matches = userRepository.findAllByEmailIgnoreCase(loginId);
        if (matches.size() > 1) throw new BusinessException("Enter the store code to select your account");
        if (matches.size() == 1) return matches.get(0);
        return userRepository.findByUserId(loginId)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }

    @Override
    public List<UserResponse> readUsers() {
        String storeId = StoreContext.getStoreId();
        StoreSettingsEntity store = storeSettingsService.getSettingsForStore(storeId);
        return userRepository.findAllByStoreId(storeId).stream()
                .map(u -> convertToResponse(u, store))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public UserResponse updateUserRole(String id, String role) {
        String storeId = StoreContext.getStoreId();
        UserEntity user = userRepository.findByUserIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        String nextRole = normalizeRole(role);
        if (!"ROLE_ADMIN".equals(nextRole) && "ROLE_ADMIN".equals(user.getRole())) {
            guardAdminLockout(user, storeId, "demoted");
        }
        user.setRole(nextRole);
        user = userRepository.save(user);
        auditLogService.logForStore(storeId, "UPDATE_USER_ROLE", "USER", id,
                "Updated role for " + user.getEmail() + " to " + user.getRole());
        return convertToResponse(user);
    }

    @Override
    @Transactional
    public UserResponse updateUserAccess(String id, boolean approved) {
        String storeId = StoreContext.getStoreId();
        UserEntity user = userRepository.findByUserIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        if (!approved) {
            guardAdminLockout(user, storeId, "revoked");
        }
        user.setAccessApproved(approved);
        user = userRepository.save(user);
        auditLogService.logForStore(storeId, approved ? "GRANT_USER_ACCESS" : "REVOKE_USER_ACCESS", "USER", id,
                (approved ? "Granted access to " : "Revoked access from ") + user.getEmail());
        return convertToResponse(user);
    }

    @Override
    @Transactional
    public UserResponse resetUserPassword(String id, String newPassword) {
        String storeId = StoreContext.getStoreId();
        validatePassword(newPassword);
        UserEntity user = userRepository.findByUserIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        if (!"ROLE_USER".equals(user.getRole())) {
            throw new BusinessException("Admins can use this action only to reset a cashier password");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setAuthVersion((user.getAuthVersion() == null ? 0 : user.getAuthVersion()) + 1);
        user = userRepository.save(user);
        auditLogService.logForStore(storeId, "ADMIN_RESET_PASSWORD", "USER", id,
                "Administrator reset password for " + user.getEmail());
        return convertToResponse(user);
    }

    @Override
    @Transactional
    public void changeOwnPassword(String loginId, String currentPassword, String newPassword) {
        UserEntity user = findUser(loginId);
        if (!"ROLE_ADMIN".equals(user.getRole()) && (currentPassword == null || currentPassword.isBlank()
                || !passwordEncoder.matches(currentPassword, user.getPassword()))) {
            throw new BusinessException("Current password is incorrect");
        }
        validatePassword(newPassword);
        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        auditLogService.logForStore(user.getStoreId(), "CHANGE_PASSWORD", "USER", user.getUserId(),
                "Updated own account password for " + user.getEmail());
    }

    @Override
    @Transactional
    public String resetAdminPasswordWithRecoveryCode(String email, String recoveryCode, String newPassword) {
        String cleanEmail = normalizeEmail(email);
        if (recoveryCode == null || recoveryCode.isBlank()) {
            throw new BusinessException("Store recovery code is required");
        }
        validatePassword(newPassword);
        String normalizedCode = recoveryCode.trim().toUpperCase(Locale.ROOT);
        UserEntity user = null;
        StoreSettingsEntity store = null;
        for (UserEntity candidate : userRepository.findAllByEmailIgnoreCase(cleanEmail)) {
            if (!"ROLE_ADMIN".equals(candidate.getRole()) || !Boolean.TRUE.equals(candidate.getAccessApproved())) continue;
            StoreSettingsEntity candidateStore = storeSettingsService.getSettingsForStore(candidate.getStoreId());
            if (candidateStore.getRecoveryCodeHash() != null
                    && passwordEncoder.matches(normalizedCode, candidateStore.getRecoveryCodeHash())) {
                user = candidate;
                store = candidateStore;
                break;
            }
        }
        if (user == null || store == null) throw new BusinessException("Invalid email or store recovery code");
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setAuthVersion((user.getAuthVersion() == null ? 0 : user.getAuthVersion()) + 1);
        userRepository.save(user);
        // Recovery codes are single-use: invalidate the used key immediately and rotate in a fresh backup code.
        String nextRecoveryCode = generateRecoveryCode();
        storeSettingsService.saveRecoveryCodeHash(user.getStoreId(), passwordEncoder.encode(nextRecoveryCode));
        auditLogService.logForStore(user.getStoreId(), "ADMIN_RECOVERY_RESET", "USER", user.getUserId(),
                "Reset store administrator password with recovery code for " + user.getEmail());
        return nextRecoveryCode;
    }

    @Override
    @Transactional
    public String regenerateStoreRecoveryCode() {
        String storeId = StoreContext.getStoreId();
        String rawCode = generateRecoveryCode();
        storeSettingsService.saveRecoveryCodeHash(storeId, passwordEncoder.encode(rawCode));
        auditLogService.logForStore(storeId, "GENERATE_RECOVERY_CODE", "SETTINGS", storeId,
                "Generated a new store recovery code");
        return rawCode;
    }

    private String generateRecoveryCode() {
        final String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder("HK-");
        for (int i = 0; i < 8; i++) {
            if (i == 4) sb.append('-');
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    @Override
    @Transactional
    public void requestUserDeletionOtp(String id, String adminLoginId) {
        String storeId = StoreContext.getStoreId();
        UserEntity admin = findByLoginIdentifier(adminLoginId)
                .filter(user -> "ROLE_ADMIN".equals(user.getRole()) && Boolean.TRUE.equals(user.getAccessApproved()))
                .orElseThrow(() -> new BusinessException("An active administrator account is required"));
        if (!storeId.equals(admin.getStoreId())) {
            throw new BusinessException("Administrator account does not belong to this store");
        }
        UserEntity user = userRepository.findByUserIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        if (user.getUserId().equals(admin.getUserId())) {
            throw new BusinessException("You cannot remove your own signed-in administrator account");
        }
        emailOtpService.send(normalizeEmail(admin.getEmail()), "DELETE_CASHIER");
    }

    @Override
    @Transactional
    public void deleteUser(String id, String adminLoginId, String code) {
        String storeId = StoreContext.getStoreId();
        UserEntity admin = findByLoginIdentifier(adminLoginId)
                .filter(user -> "ROLE_ADMIN".equals(user.getRole()) && Boolean.TRUE.equals(user.getAccessApproved()))
                .orElseThrow(() -> new BusinessException("An active administrator account is required"));
        if (!storeId.equals(admin.getStoreId())) {
            throw new BusinessException("Administrator account does not belong to this store");
        }
        UserEntity user = userRepository.findByUserIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        if (user.getUserId().equals(admin.getUserId())) {
            throw new BusinessException("You cannot remove your own signed-in administrator account");
        }
        guardAdminLockout(user, storeId, "deleted");
        emailOtpService.verify(normalizeEmail(admin.getEmail()), "DELETE_CASHIER", code);
        userRepository.delete(user);
        auditLogService.logForStore(storeId, "DELETE_USER", "USER", id, "Deleted user " + user.getEmail());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getMyProfile(String loginId) {
        UserEntity user = findByLoginId(loginId);
        return toProfileMap(user);
    }

    @Override
    @Transactional
    public Map<String, Object> updateMyProfileImage(String loginId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Select a profile photo to upload");
        }
        UserEntity user = findByLoginId(loginId);
        String storeId = user.getStoreId() != null ? user.getStoreId() : StoreContext.getStoreId();
        try {
            String ext = StringUtils.getFilenameExtension(file.getOriginalFilename());
            String fileName = "profile-" + user.getUserId() + "-" + UUID.randomUUID().toString().substring(0, 8)
                    + (ext != null && !ext.isBlank() ? "." + ext : ".png");
            Path uploadPath = Paths.get("uploads", storeId, "profiles").toAbsolutePath().normalize();
            Files.createDirectories(uploadPath);
            Files.copy(file.getInputStream(), uploadPath.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
            user.setProfileImageUrl(appBaseUrl + "/uploads/" + storeId + "/profiles/" + fileName);
            userRepository.save(user);
            return toProfileMap(user);
        } catch (IOException ex) {
            throw new BusinessException("Failed to upload profile picture: " + ex.getMessage());
        }
    }

    @Override
    @Transactional
    public Map<String, Object> removeMyProfileImage(String loginId) {
        UserEntity user = findByLoginId(loginId);
        user.setProfileImageUrl(null);
        userRepository.save(user);
        return toProfileMap(user);
    }

    private UserEntity findByLoginId(String loginId) {
        String activeStoreId = StoreContext.getActiveStoreId();
        if (activeStoreId != null && !activeStoreId.isBlank()) {
            return userRepository.findByEmailIgnoreCaseAndStoreId(loginId, activeStoreId)
                    .or(() -> userRepository.findByUserIdAndStoreId(loginId, activeStoreId))
                    .orElseThrow(() -> new UsernameNotFoundException("User not found: " + loginId));
        }
        return userRepository.findByEmailIgnoreCase(loginId)
                .or(() -> userRepository.findByUserId(loginId))
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + loginId));
    }

    private Map<String, Object> toProfileMap(UserEntity user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", user.getUserId());
        map.put("name", user.getName() != null ? user.getName() : "");
        map.put("email", user.getEmail() != null ? user.getEmail() : "");
        map.put("role", user.getRole() != null ? user.getRole() : "ROLE_USER");
        map.put("profileImageUrl", user.getProfileImageUrl());
        return map;
    }

    private void guardAdminLockout(UserEntity targetUser, String storeId, String actionVerb) {
        String currentActor = auditLogService.currentActor();
        if (currentActor != null && targetUser.getEmail().equalsIgnoreCase(currentActor)) {
            throw new BusinessException("Your own active account cannot be " + actionVerb);
        }
        if ("ROLE_ADMIN".equals(targetUser.getRole()) && Boolean.TRUE.equals(targetUser.getAccessApproved())) {
            if (Boolean.TRUE.equals(targetUser.getInitialAdmin())) {
                throw new BusinessException("An active first administrator account cannot be " + actionVerb);
            }
            if (userRepository.countByStoreIdAndRoleAndAccessApprovedTrue(storeId, "ROLE_ADMIN") <= 1) {
                throw new BusinessException("At least one active administrator is required for this store");
            }
        }
    }
}
