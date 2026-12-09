package in.smitapriya.billingsoftware.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;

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
}
