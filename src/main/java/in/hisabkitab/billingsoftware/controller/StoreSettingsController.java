package in.hisabkitab.billingsoftware.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import in.hisabkitab.billingsoftware.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class StoreSettingsController {

    private final StoreSettingsService storeSettingsService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    @GetMapping("/settings")
    public StoreSettingsEntity getStoreSettings() {
        return storeSettingsService.getSettings();
    }

    @GetMapping("/settings/public")
    public StoreSettingsEntity getPublicStoreSettings(@RequestParam(required = false) String storeCode) {
        return storeSettingsService.getPublicSettings(storeCode);
    }

    @PutMapping("/admin/settings")
    public StoreSettingsEntity updateStoreSettings(
            @RequestPart("settings") String settingsJson,
            @RequestPart(value = "file", required = false) MultipartFile logoFile) {
        StoreSettingsEntity incoming;
        try {
            JsonNode settings = objectMapper.readTree(settingsJson);
            if (settings == null || !settings.isObject()) {
                throw new IllegalArgumentException("Settings must be a JSON object");
            }
            incoming = StoreSettingsEntity.builder()
                    .shopName(text(settings, "shopName"))
                    .shopType(text(settings, "shopType"))
                    .tagline(text(settings, "tagline"))
                    .gstin(text(settings, "gstin"))
                    .phone(text(settings, "phone"))
                    .email(text(settings, "email"))
                    .address(text(settings, "address"))
                    .upiVpa(text(settings, "upiVpa"))
                    .receiptFooter(text(settings, "receiptFooter"))
                    .loyaltyEnabled(boolVal(settings, "loyaltyEnabled"))
                    .loyaltyEarnPercent(doubleVal(settings, "loyaltyEarnPercent"))
                    .loyaltyPointValue(doubleVal(settings, "loyaltyPointValue"))
                    .loyaltyMinOrderAmount(doubleVal(settings, "loyaltyMinOrderAmount"))
                    .loyaltyValidUntil(dateVal(settings, "loyaltyValidUntil"))
                    .logoUrl(text(settings, "logoUrl"))
                    .build();
        } catch (Exception e) {
            throw new BusinessException("Invalid settings payload: " + e.getMessage());
        }
        return storeSettingsService.updateSettings(incoming, logoFile);
    }

    @PatchMapping("/admin/settings/loyalty")
    public StoreSettingsEntity updateLoyaltySettings(@RequestBody JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException("Loyalty settings payload is required");
        }
        return storeSettingsService.updateLoyaltySettings(
                boolVal(body, "loyaltyEnabled"),
                doubleVal(body, "loyaltyEarnPercent"),
                doubleVal(body, "loyaltyPointValue"),
                doubleVal(body, "loyaltyMinOrderAmount"),
                dateVal(body, "loyaltyValidUntil"),
                body.has("loyaltyValidUntil"));
    }

    @PostMapping("/admin/settings/recovery-code")
    public Map<String, String> generateRecoveryCode() {
        String code = userService.regenerateStoreRecoveryCode();
        return Map.of(
                "recoveryCode", code,
                "message", "Save this Store Recovery Code safely. Generating a new code replaces any previous one."
        );
    }

    private String text(JsonNode source, String field) {
        JsonNode value = source.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private Boolean boolVal(JsonNode source, String field) {
        JsonNode value = source.get(field);
        return value == null || value.isNull() ? null : value.asBoolean();
    }

    private Double doubleVal(JsonNode source, String field) {
        JsonNode value = source.get(field);
        if (value == null || value.isNull()) return null;
        if (value.isNumber()) return value.asDouble();
        String raw = value.asText("").trim();
        return raw.isEmpty() ? null : Double.parseDouble(raw);
    }

    private LocalDate dateVal(JsonNode source, String field) {
        JsonNode value = source.get(field);
        if (value == null || value.isNull()) return null;
        String raw = value.asText("").trim();
        return raw.isEmpty() ? null : LocalDate.parse(raw);
    }
}
