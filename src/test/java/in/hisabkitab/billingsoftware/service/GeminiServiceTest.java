package in.hisabkitab.billingsoftware.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiServiceTest {

    @Test
    void isConfiguredAndThrowsWhenKeyMissing() {
        GeminiService service = new GeminiService(RestClient.builder().build(), RestClient.builder().build());
        ReflectionTestUtils.setField(service, "geminiApiKey", "");

        assertFalse(service.isConfigured());
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> service.generateText("Hello"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());

        ReflectionTestUtils.setField(service, "geminiApiKey", "test-key-value");
        assertTrue(service.isConfigured());
    }

    @Test
    void extractsGeneratedImageFromInteractionsStepContent() {
        RestClient.Builder imageBuilder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(imageBuilder).build();
        server.expect(requestTo("https://images.example.test/v1beta/interactions"))
                .andRespond(withSuccess("""
                        {"steps":[{"type":"model_output","content":[
                          {"type":"image","data":"aGVsbG8=","mime_type":"image/png"}
                        ]}]}
                        """, MediaType.APPLICATION_JSON));
        GeminiService service = new GeminiService(RestClient.builder().build(), imageBuilder.build());
        ReflectionTestUtils.setField(service, "geminiApiKey", "test-key-value");
        ReflectionTestUtils.setField(service, "geminiImageApiUrl", "https://images.example.test/v1beta/interactions");

        GeminiService.GeneratedImage image = service.generateImage("test image");

        assertEquals("aGVsbG8=", image.base64());
        assertEquals("image/png", image.mimeType());
        server.verify();
    }
}
