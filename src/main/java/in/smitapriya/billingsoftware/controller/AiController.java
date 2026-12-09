package in.smitapriya.billingsoftware.controller;

import in.smitapriya.billingsoftware.service.AiCopilotService;
import in.smitapriya.billingsoftware.service.AiOperationsService;
import in.smitapriya.billingsoftware.service.ForecastService;
import in.smitapriya.billingsoftware.service.GeminiService;
import in.smitapriya.billingsoftware.io.InvoiceReceiveRequest;
import in.smitapriya.billingsoftware.io.PurchasePlanRequest;
import in.smitapriya.billingsoftware.io.VoiceCartRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
public class AiController {
    private final AiCopilotService aiCopilotService;
    private final GeminiService geminiService;
    private final ForecastService forecastService;
    private final AiOperationsService aiOperationsService;

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("configured", geminiService.isConfigured());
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
}
