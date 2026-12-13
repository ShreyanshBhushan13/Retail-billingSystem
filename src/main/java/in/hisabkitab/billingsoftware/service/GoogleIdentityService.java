package in.hisabkitab.billingsoftware.service;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class GoogleIdentityService {
    private static final Logger log = LoggerFactory.getLogger(GoogleIdentityService.class);
    private final JwtDecoder googleJwtDecoder;

    @Value("${app.auth.google.client-id:}")
    private String clientId;

    public GoogleIdentity verify(String credential) {
        if (!StringUtils.hasText(clientId)) {
            throw new IllegalStateException("Google sign-in is not configured on the server");
        }
        if (!StringUtils.hasText(credential)) {
            throw new IllegalArgumentException("Google sign-in credential is required");
        }
        try {
            Jwt jwt = googleJwtDecoder.decode(credential);
            String email = jwt.getClaimAsString("email");
            Boolean verified = jwt.getClaimAsBoolean("email_verified");
            if (!Boolean.TRUE.equals(verified) || !StringUtils.hasText(email)) {
                throw new IllegalArgumentException("Use a Google account with a verified email address");
            }
            String cleanEmail = email.trim().toLowerCase();
            String name = jwt.getClaimAsString("name");
            if (!StringUtils.hasText(name)) name = cleanEmail.substring(0, cleanEmail.indexOf('@'));
            return new GoogleIdentity(cleanEmail, name);
        } catch (JwtException exception) {
            log.warn("Google credential verification failed: {}", exception.getMessage());
            throw new IllegalArgumentException(
                    "Google sign-in could not be verified. Check that the client IDs match and the backend can reach Google's certificate service.");
        }
    }

    public record GoogleIdentity(String email, String name) {}
}
