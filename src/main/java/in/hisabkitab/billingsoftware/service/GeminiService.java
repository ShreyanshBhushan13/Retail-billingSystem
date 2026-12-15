package in.hisabkitab.billingsoftware.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class GeminiService {

    private static final List<String> FALLBACK_URLS = List.of(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent",
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3-flash-preview:generateContent",
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-lite:generateContent"
    );

    private final RestClient restClient;
    private final RestClient imageRestClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${gemini.api.key:}")
    private String geminiApiKey;

    @Value("${gemini.api.url:https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent}")
    private String geminiApiUrl;

    @Value("${gemini.image.api.url:https://generativelanguage.googleapis.com/v1beta/interactions}")
    private String geminiImageApiUrl;

    @Value("${gemini.image.model:gemini-3.1-flash-image}")
    private String geminiImageModel;

    public GeminiService(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            @Qualifier("geminiImageRestClient") RestClient geminiImageRestClient) {
        this.restClient = geminiRestClient;
        this.imageRestClient = geminiImageRestClient;
    }

    public boolean isConfigured() {
        return geminiApiKey != null && !geminiApiKey.isBlank();
    }

    public String generateText(String prompt) {
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt))))
        );
        return executeGenerateContent(body);
    }

    public String generateJson(String prompt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt)))));
        body.put("generationConfig", Map.of(
                "responseMimeType", "application/json",
                "temperature", 0.3
        ));
        return stripMarkdownFence(executeGenerateContent(body));
    }

    public String generateJsonFromImage(String prompt, byte[] imageBytes, String mimeType) {
        String safeMime = (mimeType != null && !mimeType.isBlank()) ? mimeType : "image/jpeg";
        String base64 = Base64.getEncoder().encodeToString(imageBytes);

        Map<String, Object> inlineData = Map.of(
                "mimeType", safeMime,
                "data", base64
        );
        List<Map<String, Object>> parts = List.of(
                Map.of("text", prompt),
                Map.of("inlineData", inlineData)
        );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
        body.put("generationConfig", Map.of(
                "responseMimeType", "application/json",
                "temperature", 0.2
        ));
        return stripMarkdownFence(executeGenerateContent(body));
    }

    public GeneratedImage generateImage(String prompt) {
        if (!isConfigured()) {
            throw new BusinessException("Gemini API key is not configured.");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", geminiImageModel);
        requestBody.put("input", List.of(Map.of("type", "text", "text", prompt)));
        requestBody.put("response_format", Map.of(
                "type", "image",
                "mime_type", "image/png",
                "aspect_ratio", "1:1",
                "image_size", "1K"
        ));

        try {
            String rawResponse = imageRestClient.post()
                    .uri(geminiImageApiUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", geminiApiKey.trim())
                    .header("Api-Revision", "2026-05-20")
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode image = root.path("output_image");
            if (image.path("data").asText().isBlank()) image = findImagePart(root.path("output"));
            if (image == null || image.path("data").asText().isBlank()) image = findImagePart(root.path("steps"));
            if (image == null || image.path("data").asText().isBlank()) image = findImagePart(root);
            String base64 = image == null ? "" : image.path("data").asText("");
            if (base64.isBlank()) {
                List<String> responseFields = new ArrayList<>();
                root.fieldNames().forEachRemaining(responseFields::add);
                log.warn("Gemini image response contained no image; status={}, fields={}",
                        root.path("status").asText("unknown"), responseFields);
                throw new BusinessException("Gemini did not return a generated image.");
            }
            return new GeneratedImage(base64, image.path("mime_type").asText("image/png"));
        } catch (BusinessException e) {
            throw e;
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            log.warn("Gemini image endpoint returned HTTP {}", status);
            if (status == 429) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Gemini image generation quota is exhausted. Check the image model quota or billing, then retry.");
            }
            if (status == 401 || status == 403) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Gemini image generation is not enabled for this API key. Check the key and image model access.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Gemini could not generate the product image. Please retry later.");
        } catch (Exception e) {
            log.warn("Gemini image endpoint failed ({})", e.getClass().getSimpleName());
            throw new BusinessException("Gemini image generation failed: " + e.getMessage());
        }
    }

    private JsonNode findImagePart(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isObject()) {
            if ("image".equalsIgnoreCase(node.path("type").asText())
                    && !node.path("data").asText().isBlank()) return node;
            var fields = node.fields();
            while (fields.hasNext()) {
                JsonNode found = findImagePart(fields.next().getValue());
                if (found != null) return found;
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                JsonNode found = findImagePart(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    public record GeneratedImage(String base64, String mimeType) {}

    public String generateTextFromImage(String prompt, byte[] imageBytes, String mimeType) {
        String safeMime = (mimeType != null && !mimeType.isBlank()) ? mimeType : "image/jpeg";
        String base64 = Base64.getEncoder().encodeToString(imageBytes);

        Map<String, Object> inlineData = Map.of(
                "mimeType", safeMime,
                "data", base64
        );
        List<Map<String, Object>> parts = List.of(
                Map.of("text", prompt),
                Map.of("inlineData", inlineData)
        );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", List.of(Map.of("role", "user", "parts", parts)));
        return executeGenerateContent(body);
    }

    private List<String> candidateEndpoints() {
        Set<String> urls = new LinkedHashSet<>();
        if (geminiApiUrl != null && !geminiApiUrl.isBlank()) {
            urls.add(geminiApiUrl.trim());
        }
        urls.addAll(FALLBACK_URLS);
        return new ArrayList<>(urls);
    }

    private String executeGenerateContent(Map<String, Object> requestBody) {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "AI setup is incomplete. Configure the Gemini key on the backend.");
        }

        List<String> endpoints = candidateEndpoints();
        long deadlineMs = System.currentTimeMillis() + 10_000L;

        for (int i = 0; i < endpoints.size(); i++) {
            if (i > 0 && System.currentTimeMillis() >= deadlineMs) {
                break;
            }
            String endpoint = endpoints.get(i);
            try {
                String rawResponse = restClient.post()
                        .uri(endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-goog-api-key", geminiApiKey.trim())
                        .body(requestBody)
                        .retrieve()
                        .body(String.class);

                return extractResponseText(rawResponse);
            } catch (HttpStatusCodeException httpEx) {
                int code = httpEx.getStatusCode().value();
                log.warn("Gemini endpoint {} returned HTTP {}", endpoint, code);
                if (code == 401 || code == 403) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "AI could not connect. Check the Gemini key and its access settings.");
                }
                if (code == 429) {
                    throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                            "AI usage limit reached. Check your Gemini account or try again later.");
                }
                if (code >= 500 || code == 404) {
                    sleepQuietly(350L);
                    continue;
                }
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "AI could not complete that request. Please check the details and try again.");
            } catch (BusinessException be) {
                throw be;
            } catch (ResourceAccessException ex) {
                log.warn("Gemini endpoint {} could not be reached: {}", endpoint, ex.getMessage());
                if (i < endpoints.size() - 1) {
                    sleepQuietly(350L);
                    continue;
                }
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The AI assistant is temporarily busy. Please try again in a moment.", ex);
            } catch (Exception ex) {
                log.warn("Gemini endpoint {} failed: {}", endpoint, ex.getClass().getSimpleName());
                sleepQuietly(350L);
            }
        }

        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI service is temporarily unavailable. Please try again in a moment.");
    }

    private String extractResponseText(String rawResponse) throws Exception {
        JsonNode root = objectMapper.readTree(rawResponse);
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new BusinessException("Gemini returned no candidates.");
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            throw new BusinessException("Gemini response contained no text parts.");
        }
        StringBuilder textBuilder = new StringBuilder();
        for (JsonNode part : parts) {
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            String partText = part.path("text").asText("");
            if (!partText.isBlank()) {
                textBuilder.append(partText);
            }
        }
        String text = textBuilder.toString().trim();
        if (text.isBlank()) {
            throw new BusinessException("Gemini returned an empty response.");
        }
        return text;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private String stripMarkdownFence(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }
}
