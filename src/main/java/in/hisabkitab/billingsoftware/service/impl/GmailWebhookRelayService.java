package in.hisabkitab.billingsoftware.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Slf4j
public class GmailWebhookRelayService {
    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.mail.gmail-webhook-url:}")
    private String webhookUrl;

    @Value("${app.mail.gmail-webhook-secret:}")
    private String webhookSecret;

    @Value("${app.frontend.url:https://hisabkitab-pos.vercel.app}")
    private String frontendBaseUrl;

    public GmailWebhookRelayService() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4_000);
        factory.setReadTimeout(8_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return webhookUrl != null && !webhookUrl.isBlank();
    }

    public void sendEmail(String to, String subject, String plainText, String htmlText) {
        if (!isConfigured()) {
            throw new IllegalStateException("Gmail HTTPS webhook is not configured");
        }
        String base = (frontendBaseUrl == null || frontendBaseUrl.isBlank())
                ? "https://hisabkitab-pos.vercel.app"
                : frontendBaseUrl.trim().replaceAll("/+$", "");
        String resolvedHtml = (htmlText == null ? "" : htmlText)
                .replace("cid:hisabkitabLogo", base + "/hisabkitab-logo.png")
                .replace("cid:storeLogo", base + "/default-store-logo.png");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("secret", webhookSecret == null ? "" : webhookSecret.trim());
        payload.put("to", to);
        payload.put("subject", subject);
        payload.put("text", plainText == null ? "" : plainText);
        payload.put("html", resolvedHtml);
        payload.put("fromName", "HisabKitab");

        String raw = restClient.post()
                .uri(webhookUrl.trim())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .body(String.class);

        if (raw != null && raw.trim().startsWith("{")) {
            try {
                JsonNode node = objectMapper.readTree(raw);
                if (node.has("ok") && !node.path("ok").asBoolean(true)) {
                    throw new IllegalStateException(node.path("error").asText("Gmail relay rejected request"));
                }
            } catch (IllegalStateException ise) {
                throw ise;
            } catch (Exception ignored) {
                // Non-JSON or HTML redirect from Apps Script still succeeded if 2xx
            }
        }
        log.info("Sent email via Gmail HTTPS relay to {}", to);
    }
}
