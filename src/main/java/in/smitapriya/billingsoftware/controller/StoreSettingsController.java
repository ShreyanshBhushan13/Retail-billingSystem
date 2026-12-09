package in.smitapriya.billingsoftware.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import in.smitapriya.billingsoftware.entity.StoreSettingsEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.service.StoreSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class StoreSettingsController {

    private final StoreSettingsService storeSettingsService;

    @GetMapping({"/settings", "/settings/public"})
    public StoreSettingsEntity getStoreSettings() {
        return storeSettingsService.getSettings();
    }

    @PutMapping("/admin/settings")
    public StoreSettingsEntity updateStoreSettings(
            @RequestPart("settings") String settingsJson,
            @RequestPart(value = "file", required = false) MultipartFile logoFile) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            StoreSettingsEntity req = mapper.readValue(settingsJson, StoreSettingsEntity.class);
            return storeSettingsService.updateSettings(req, logoFile);
        } catch (Exception e) {
            throw new BusinessException("Invalid settings payload: " + e.getMessage());
        }
    }
}
