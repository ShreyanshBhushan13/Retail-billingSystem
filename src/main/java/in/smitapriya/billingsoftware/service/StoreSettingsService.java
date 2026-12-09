package in.smitapriya.billingsoftware.service;

import in.smitapriya.billingsoftware.entity.StoreSettingsEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.repository.StoreSettingsRepository;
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
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StoreSettingsService {

    private static final long SETTINGS_ID = 1L;

    private final StoreSettingsRepository storeSettingsRepository;
    private final AuditLogService auditLogService;

    @Value("${app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    @Value("${app.upi.vpa:retailpos@upi}")
    private String defaultUpiVpa;

    @Value("${app.upi.merchant-name:Retail POS Store}")
    private String defaultShopName;

    public StoreSettingsEntity getSettings() {
        return storeSettingsRepository.findById(SETTINGS_ID)
                .orElseGet(() -> storeSettingsRepository.save(StoreSettingsEntity.builder()
                        .id(SETTINGS_ID)
                        .shopName(defaultShopName)
                        .tagline("Smart Billing & Inventory")
                        .upiVpa(defaultUpiVpa)
                        .receiptFooter("Thank you for shopping with us!")
                        .build()));
    }

    public StoreSettingsEntity updateSettings(StoreSettingsEntity incoming, MultipartFile logoFile) {
        StoreSettingsEntity current = getSettings();

        if (incoming.getShopName() != null && !incoming.getShopName().isBlank()) {
            current.setShopName(incoming.getShopName().trim());
        }
        if (incoming.getTagline() != null) {
            current.setTagline(incoming.getTagline().trim());
        }
        if (incoming.getGstin() != null) {
            current.setGstin(incoming.getGstin().trim().toUpperCase());
        }
        if (incoming.getPhone() != null) {
            current.setPhone(incoming.getPhone().trim());
        }
        if (incoming.getAddress() != null) {
            current.setAddress(incoming.getAddress().trim());
        }
        if (incoming.getUpiVpa() != null && !incoming.getUpiVpa().isBlank()) {
            current.setUpiVpa(incoming.getUpiVpa().trim());
        }
        if (incoming.getReceiptFooter() != null) {
            current.setReceiptFooter(incoming.getReceiptFooter().trim());
        }

        if (logoFile != null && !logoFile.isEmpty()) {
            try {
                String ext = StringUtils.getFilenameExtension(logoFile.getOriginalFilename());
                String fileName = "shop-logo-" + UUID.randomUUID() + (ext != null && !ext.isBlank() ? "." + ext : ".png");
                Path uploadPath = Paths.get("uploads").toAbsolutePath().normalize();
                Files.createDirectories(uploadPath);
                Files.copy(logoFile.getInputStream(), uploadPath.resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
                current.setLogoUrl(appBaseUrl + "/uploads/" + fileName);
            } catch (IOException e) {
                throw new BusinessException("Failed to upload shop logo: " + e.getMessage());
            }
        }

        StoreSettingsEntity saved = storeSettingsRepository.save(current);
        auditLogService.log("UPDATE_STORE_SETTINGS", "SETTINGS", "1",
                "Updated shopName='" + saved.getShopName() + "' upiVpa=" + saved.getUpiVpa());
        return saved;
    }
}
