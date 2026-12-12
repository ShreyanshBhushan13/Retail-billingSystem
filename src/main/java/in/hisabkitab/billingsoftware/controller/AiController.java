package in.hisabkitab.billingsoftware.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.service.AiCopilotService;
import in.hisabkitab.billingsoftware.service.AiOperationsService;
import in.hisabkitab.billingsoftware.service.AiRetailAdvisorService;
import in.hisabkitab.billingsoftware.service.ForecastService;
import in.hisabkitab.billingsoftware.service.GeminiService;
import in.hisabkitab.billingsoftware.io.InvoiceReceiveRequest;
import in.hisabkitab.billingsoftware.io.PurchasePlanRequest;
import in.hisabkitab.billingsoftware.io.VoiceCartRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
@Slf4j
public class AiController {
    private final AiCopilotService aiCopilotService;
    private final GeminiService geminiService;
    private final ForecastService forecastService;
    private final AiOperationsService aiOperationsService;
    private final AiRetailAdvisorService aiRetailAdvisorService;
    private final ObjectMapper objectMapper;

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("configured", geminiService.isConfigured());
    }

    @PostMapping("/admin/category-image")
    public Map<String, String> generateCategoryImage(@RequestBody Map<String, String> body) {
        String categoryName = validateCategoryName(body);
        try {
            GeminiService.GeneratedImage image = generateCategoryIllustration(categoryName);
            return Map.of("source", "gemini", "imageBase64", image.base64(), "mimeType", image.mimeType());
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Gemini category image unavailable ({})", ex.getClass().getSimpleName());
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Gemini could not create a category image. You can still save the category without one.");
        }
    }

    @PostMapping("/admin/category-autofill")
    public Map<String, Object> autofillCategory(@RequestBody Map<String, String> body) {
        String categoryName = validateCategoryName(body);
        String language = body != null && body.get("language") != null && !body.get("language").isBlank()
                ? body.get("language").trim()
                : "English";

        CompletableFuture<String> descriptionFuture = CompletableFuture.supplyAsync(() -> {
            try {
                String prompt = """
                        Write 1 concise retail catalog sentence in %s describing the "%s" category.
                        JSON only: {"suggestedDescription": string}
                        """.formatted(language, categoryName);
                String json = geminiService.generateJson(prompt);
                Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
                return String.valueOf(parsed.getOrDefault("suggestedDescription", "")).trim();
            } catch (Exception ex) {
                throw new CompletionException(ex);
            }
        });

        CompletableFuture<GeminiService.GeneratedImage> imageFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return generateCategoryIllustration(categoryName);
            } catch (RuntimeException ex) {
                log.debug("Optional category image skipped during autofill ({})", ex.getClass().getSimpleName());
                return null;
            }
        });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("source", "gemini");
        try {
            result.put("suggestedDescription", descriptionFuture.join());
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof ResponseStatusException rse) {
                throw rse;
            }
            log.warn("Gemini category description unavailable ({})", cause == null ? "unknown" : cause.getClass().getSimpleName());
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Gemini could not generate a category description right now.");
        }

        GeminiService.GeneratedImage image = imageFuture.join();
        if (image != null) {
            result.put("generatedImageBase64", image.base64());
            result.put("generatedImageMimeType", image.mimeType());
        }
        return result;
    }

    private String validateCategoryName(Map<String, String> body) {
        String categoryName = body == null || body.get("name") == null ? "" : body.get("name").trim();
        if (categoryName.isBlank()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Enter a category name first.");
        }
        if (categoryName.length() > 100) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Category names must be 100 characters or fewer.");
        }
        return categoryName;
    }

    private GeminiService.GeneratedImage generateCategoryIllustration(String categoryName) {
        return geminiService.generateImage("""
                Create a clean square category illustration for a retail store catalog.
                Category: %s.
                Show a simple recognizable group of products related to the category on a neat light background.
                Use no words, logos, labels, prices, or barcodes. This is an illustrative image, not a verified product photo.
                """.formatted(categoryName));
    }

    @PostMapping("/ask")
    public Map<String, Object> ask(@RequestBody Map<String, String> body) {
        return aiCopilotService.askStoreCopilot(body.get("question"), body.get("language"));
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "question", required = false) String question,
            @RequestParam(value = "history", required = false) String history,
            @RequestParam(value = "language", required = false) String language) {
        return aiCopilotService.chatMultimodal(file, question, history, language);
    }

    @PostMapping("/restock-plan")
    public Map<String, Object> restockPlan(@RequestBody(required = false) Map<String, String> body) {
        String lang = body != null ? body.get("language") : null;
        return aiCopilotService.generateRestockPlan(lang);
    }

    @GetMapping("/forecast")
    public Map<String, Object> demandForecast(
            @RequestParam(value = "force", defaultValue = "false") boolean force,
            @RequestParam(value = "language", defaultValue = "English") String language) {
        return forecastService.generateDemandForecastAndMarketInsights(force, language);
    }

    @GetMapping("/anomalies")
    public Map<String, Object> anomalies() {
        return aiOperationsService.getAnomalies();
    }

    @PostMapping("/voice-cart")
    public Map<String, Object> voiceCart(@RequestBody VoiceCartRequest request) {
        return aiOperationsService.parseVoiceCart(request);
    }

    @PostMapping("/admin/invoice-scan")
    public Map<String, Object> scanInvoice(@RequestPart("file") MultipartFile file) {
        return aiOperationsService.scanInvoice(file);
    }

    @PostMapping("/admin/invoice-receive")
    public Map<String, Object> receiveInvoice(@RequestBody InvoiceReceiveRequest request) {
        return aiOperationsService.receiveInvoice(request);
    }

    @PostMapping("/admin/purchase-plan")
    public Map<String, Object> purchasePlan(@RequestBody(required = false) PurchasePlanRequest request) {
        return aiOperationsService.generatePurchasePlan(request);
    }

    @GetMapping("/admin/catalog-audit")
    public Map<String, Object> catalogAudit() {
        return aiOperationsService.auditCatalog();
    }

    @GetMapping("/expiry-advisor")
    public Map<String, Object> expiryAdvisor(@RequestParam(defaultValue = "30") int days) {
        return aiRetailAdvisorService.getExpiryMarkdownAdvice(days);
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/upsell")
    public Map<String, Object> cartUpsell(@RequestBody(required = false) Map<String, Object> body) {
        Object rawIds = body != null ? body.get("itemIds") : null;
        java.util.List<String> itemIds = rawIds instanceof java.util.List<?> list
                ? list.stream().map(String::valueOf).toList()
                : java.util.List.of();
        return aiRetailAdvisorService.suggestCartUpsell(itemIds);
    }
}
