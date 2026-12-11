package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.repository.StoreSettingsRepository;
import in.hisabkitab.billingsoftware.util.IndianMobileNumber;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class StoreSettingsService {

    public static final Set<String> SUPPORTED_SHOP_TYPES = Set.of(
            "GENERAL", "GROCERY", "PHARMACY", "ELECTRONICS", "RESTAURANT", "APPAREL", "BAKERY", "HARDWARE"
    );
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final StoreSettingsRepository storeSettingsRepository;
    private final AuditLogService auditLogService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Value("${app.upi.vpa:retailpos@upi}")
    private String defaultUpiVpa;

    @Value("${app.upi.merchant-name:Retail POS Store}")
    private String defaultShopName;

    public StoreSettingsEntity getSettings() {
        return getSettingsForStore(StoreContext.getStoreId());
    }

    public StoreSettingsEntity getPublicSettings(String storeCode) {
        if (storeCode != null && !storeCode.isBlank()) {
            return storeSettingsRepository.findByStoreCodeIgnoreCase(storeCode.trim())
                    .orElseGet(() -> getSettingsForStore(StoreContext.DEFAULT_STORE_ID));
        }
        return getSettingsForStore(StoreContext.DEFAULT_STORE_ID);
    }

    public StoreSettingsEntity getSettingsForStore(String storeId) {
        String targetStoreId = (storeId == null || storeId.isBlank())
                ? StoreContext.DEFAULT_STORE_ID : storeId.trim();
        return storeSettingsRepository.findByStoreId(targetStoreId)
                .orElseGet(() -> {
                    if (!StoreContext.DEFAULT_STORE_ID.equals(targetStoreId)) {
                        throw new ResourceNotFoundException("Store not found: " + targetStoreId);
                    }
                    // Migrate any legacy single-row store record if present
                    List<StoreSettingsEntity> existing = storeSettingsRepository.findAll();
                    if (!existing.isEmpty()) {
                        StoreSettingsEntity legacy = existing.get(0);
                        legacy.setStoreId(StoreContext.DEFAULT_STORE_ID);
                        if (legacy.getStoreCode() == null || legacy.getStoreCode().isBlank()) {
                            legacy.setStoreCode(StoreContext.DEFAULT_STORE_CODE);
                        }
                        if (legacy.getShopType() == null || legacy.getShopType().isBlank()) {
                            legacy.setShopType(StoreContext.DEFAULT_SHOP_TYPE);
                        }
                        return storeSettingsRepository.save(legacy);
                    }
                    return storeSettingsRepository.save(StoreSettingsEntity.builder()
                            .storeId(StoreContext.DEFAULT_STORE_ID)
                            .storeCode(StoreContext.DEFAULT_STORE_CODE)
                            .shopType(StoreContext.DEFAULT_SHOP_TYPE)
                            .shopName(defaultShopName)
                            .tagline("Smart Billing & Inventory")
                            .upiVpa(defaultUpiVpa)
                            .receiptFooter("Thank you for shopping with us!")
                            .build());
                });
    }

    public String resolveStoreIdByCodeOrId(String codeOrId) {
        String trimmed = codeOrId == null ? "" : codeOrId.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException("Store code is required");
        }
        return storeSettingsRepository.findByStoreCodeIgnoreCase(trimmed)
                .or(() -> storeSettingsRepository.findByStoreId(trimmed))
                .map(StoreSettingsEntity::getStoreId)
                .orElseThrow(() -> new BusinessException("No store found with Store Code: " + trimmed));
    }

    public StoreSettingsEntity createStore(String shopName, String shopType, String email, String phone,
                                           String address, String gstin, String upiVpa, String receiptFooter) {
        if (shopName == null || shopName.trim().length() < 2 || shopName.trim().length() > 120) {
            throw new BusinessException("Shop name must be between 2 and 120 characters");
        }
        String cleanEmail = validateOptionalEmail(email);
        String cleanPhone = (phone != null && !phone.isBlank()) ? IndianMobileNumber.requireValid(phone.trim()) : "";
        String cleanType = normalizeShopType(shopType);
        String cleanVpa = (upiVpa != null && !upiVpa.isBlank()) ? upiVpa.trim() : defaultUpiVpa;
        String cleanFooter = (receiptFooter != null && !receiptFooter.isBlank())
                ? receiptFooter.trim() : "Thank you for shopping with us!";

        String storeId = "store-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String storeCode = generateUniqueStoreCode();

        StoreSettingsEntity created = StoreSettingsEntity.builder()
                .storeId(storeId)
                .storeCode(storeCode)
                .shopType(cleanType)
                .shopName(shopName.trim())
                .tagline(defaultTaglineForType(cleanType))
                .email(cleanEmail)
                .phone(cleanPhone)
                .address(address != null ? address.trim() : "")
                .gstin(gstin != null ? gstin.trim().toUpperCase(Locale.ROOT) : "")
                .upiVpa(cleanVpa)
                .receiptFooter(cleanFooter)
                .build();
        return storeSettingsRepository.save(created);
    }

    public void saveRecoveryCodeHash(String storeId, String recoveryCodeHash) {
        StoreSettingsEntity current = getSettingsForStore(storeId);
        current.setRecoveryCodeHash(recoveryCodeHash);
        storeSettingsRepository.save(current);
    }

    public StoreSettingsEntity updateSettings(StoreSettingsEntity incoming, MultipartFile logoFile) {
        StoreSettingsEntity current = getSettings();

        if (incoming.getShopName() != null && !incoming.getShopName().isBlank()) {
            current.setShopName(incoming.getShopName().trim());
        }
        if (incoming.getShopType() != null && !incoming.getShopType().isBlank()) {
            current.setShopType(normalizeShopType(incoming.getShopType()));
        }
        if (incoming.getTagline() != null) {
            current.setTagline(incoming.getTagline().trim());
        }
        if (incoming.getGstin() != null) {
            current.setGstin(incoming.getGstin().trim().toUpperCase(Locale.ROOT));
        }
        if (incoming.getPhone() == null || incoming.getPhone().isBlank()) {
            throw new BusinessException("Store phone is required");
        }
        current.setPhone(IndianMobileNumber.requireValid(incoming.getPhone().trim()));

        if (incoming.getEmail() == null || incoming.getEmail().isBlank()) {
            throw new BusinessException("Store email is required");
        }
        current.setEmail(validateOptionalEmail(incoming.getEmail()));

        if (incoming.getAddress() == null || incoming.getAddress().isBlank()) {
            throw new BusinessException("Store address is required");
        }
        current.setAddress(incoming.getAddress().trim());
        if (incoming.getUpiVpa() != null && !incoming.getUpiVpa().isBlank()) {
            current.setUpiVpa(incoming.getUpiVpa().trim());
        }
        if (incoming.getReceiptFooter() != null) {
            current.setReceiptFooter(incoming.getReceiptFooter().trim());
        }
        applyLoyaltyFields(
                current,
                incoming.getLoyaltyEnabled(),
                incoming.getLoyaltyEarnPercent(),
                incoming.getLoyaltyPointValue(),
                incoming.getLoyaltyMinOrderAmount(),
                incoming.getLoyaltyValidUntil(),
                incoming.getLoyaltyValidUntil() == null);

        if (incoming.getLogoUrl() != null && incoming.getLogoUrl().isBlank()) {
            current.setLogoUrl(null);
        }
        if (logoFile != null && !logoFile.isEmpty()) {
            try {
                String storeId = current.getStoreId();
                String ext = StringUtils.getFilenameExtension(logoFile.getOriginalFilename());
                String fileName = "shop-logo-" + UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
                Path uploadPath = Paths.get("uploads", storeId).toAbsolutePath().normalize();
                Files.createDirectories(uploadPath);
                Files.copy(logoFile.getInputStream(), uploadPath.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
                current.setLogoUrl(appBaseUrl + "/uploads/" + storeId + "/" + fileName);
            } catch (IOException e) {
                throw new BusinessException("Failed to upload shop logo: " + e.getMessage());
            }
        }

        StoreSettingsEntity saved = storeSettingsRepository.save(current);
        auditLogService.logForStore(saved.getStoreId(), "UPDATE_STORE_SETTINGS", "SETTINGS", saved.getStoreId(),
                "Updated shopName='" + saved.getShopName() + "' type=" + saved.getShopType() + " upiVpa=" + saved.getUpiVpa());
        return saved;
    }

    public StoreSettingsEntity updateLoyaltySettings(Boolean enabled, Double earnPercent, Double pointValue,
                                                     Double minOrderAmount, LocalDate validUntil,
                                                     boolean validUntilProvided) {
        StoreSettingsEntity current = getSettings();
        applyLoyaltyFields(current, enabled, earnPercent, pointValue, minOrderAmount, validUntil, validUntilProvided);
        StoreSettingsEntity saved = storeSettingsRepository.save(current);
        auditLogService.logForStore(saved.getStoreId(), "UPDATE_LOYALTY_SETTINGS", "SETTINGS", saved.getStoreId(),
                "Loyalty enabled=" + saved.getLoyaltyEnabled()
                        + " earnPct=" + saved.getLoyaltyEarnPercent()
                        + " pointValue=" + saved.getLoyaltyPointValue()
                        + " minOrder=" + saved.getLoyaltyMinOrderAmount());
        return saved;
    }

    private void applyLoyaltyFields(StoreSettingsEntity current, Boolean enabled, Double earnPercent,
                                    Double pointValue, Double minOrderAmount, LocalDate validUntil,
                                    boolean validUntilProvided) {
        if (enabled != null) {
            current.setLoyaltyEnabled(enabled);
        }
        if (earnPercent != null) {
            if (Double.isNaN(earnPercent) || earnPercent < 0.1 || earnPercent > 50.0) {
                throw new BusinessException("Loyalty earn rate must be between 0.1% and 50%");
            }
            current.setLoyaltyEarnPercent(Math.round(earnPercent * 100.0) / 100.0);
        }
        if (pointValue != null) {
            if (Double.isNaN(pointValue) || pointValue < 0.1 || pointValue > 1000.0) {
                throw new BusinessException("Loyalty point value must be between ₹0.10 and ₹1000");
            }
            current.setLoyaltyPointValue(Math.round(pointValue * 100.0) / 100.0);
        }
        if (minOrderAmount != null) {
            if (Double.isNaN(minOrderAmount) || minOrderAmount < 0.0) {
                throw new BusinessException("Minimum order value for loyalty cannot be negative");
            }
            current.setLoyaltyMinOrderAmount(Math.round(minOrderAmount * 100.0) / 100.0);
        }
        if (validUntilProvided) {
            current.setLoyaltyValidUntil(validUntil);
        }
    }

    public record LoyaltyRedemption(int pointsRedeemed, double discountRupees) {}

    public boolean isLoyaltyEnabled(StoreSettingsEntity store) {
        if (store == null) return true;
        if (Boolean.FALSE.equals(store.getLoyaltyEnabled())) return false;
        return store.getLoyaltyValidUntil() == null || !LocalDate.now().isAfter(store.getLoyaltyValidUntil());
    }

    public double effectiveEarnPercent(StoreSettingsEntity store) {
        return store != null && store.getLoyaltyEarnPercent() != null && store.getLoyaltyEarnPercent() > 0
                ? store.getLoyaltyEarnPercent() : 1.0;
    }

    public double effectivePointValue(StoreSettingsEntity store) {
        return store != null && store.getLoyaltyPointValue() != null && store.getLoyaltyPointValue() > 0
                ? store.getLoyaltyPointValue() : 1.0;
    }

    public double effectiveMinOrderAmount(StoreSettingsEntity store) {
        return store != null && store.getLoyaltyMinOrderAmount() != null && store.getLoyaltyMinOrderAmount() >= 0
                ? store.getLoyaltyMinOrderAmount() : 0.0;
    }

    public int calculateEarnedLoyaltyPoints(StoreSettingsEntity store, double orderAmount) {
        if (!isLoyaltyEnabled(store) || orderAmount <= 0 || orderAmount < effectiveMinOrderAmount(store)) {
            return 0;
        }
        double rewardRupees = orderAmount * (effectiveEarnPercent(store) / 100.0);
        return (int) Math.floor(rewardRupees / effectivePointValue(store));
    }

    public LoyaltyRedemption resolveLoyaltyRedemption(StoreSettingsEntity store, int requestedPoints,
                                                     double remainingSubtotal) {
        if (requestedPoints <= 0) {
            return new LoyaltyRedemption(0, 0.0);
        }
        if (!isLoyaltyEnabled(store)) {
            throw new BusinessException("Loyalty points program is currently turned off for this store");
        }
        double pointValue = effectivePointValue(store);
        int maxRedeemable = (int) Math.floor(Math.max(0.0, remainingSubtotal) / pointValue);
        int redeemed = Math.min(requestedPoints, maxRedeemable);
        double discountRupees = Math.round(redeemed * pointValue * 100.0) / 100.0;
        return new LoyaltyRedemption(redeemed, discountRupees);
    }

    public String normalizeShopType(String shopType) {
        if (shopType == null || shopType.isBlank()) {
            return StoreContext.DEFAULT_SHOP_TYPE;
        }
        String normalized = shopType.trim().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_SHOP_TYPES.contains(normalized)) {
            throw new BusinessException("Unsupported shop type: " + shopType);
        }
        return normalized;
    }

    private String defaultTaglineForType(String shopType) {
        return switch (shopType) {
            case "GROCERY" -> "Fresh Groceries & Daily Essentials";
            case "PHARMACY" -> "Medicines & Healthcare Essentials";
            case "ELECTRONICS" -> "Electronics, Gadgets & Accessories";
            case "RESTAURANT" -> "Fresh Food, Beverages & Quick Billing";
            case "APPAREL" -> "Fashion, Clothing & Lifestyle";
            case "BAKERY" -> "Freshly Baked Goods & Treats";
            case "HARDWARE" -> "Tools, Supplies & Building Hardware";
            default -> "Smart Billing & Inventory";
        };
    }

    private String validateOptionalEmail(String email) {
        if (email == null) return null;
        String trimmed = email.trim();
        if (!trimmed.isEmpty() && (trimmed.length() > 190 || !EMAIL_PATTERN.matcher(trimmed).matches())) {
            throw new BusinessException("Enter a valid store email address");
        }
        return trimmed;
    }

    private String generateUniqueStoreCode() {
        String code;
        do {
            code = "STR-" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase(Locale.ROOT);
        } while (storeSettingsRepository.existsByStoreCodeIgnoreCase(code));
        return code;
    }
}
