package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.entity.EmailOtpEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.repository.EmailOtpRepository;
import in.hisabkitab.billingsoftware.service.impl.EmailOtpDeliveryService;
import in.hisabkitab.billingsoftware.service.impl.EmailOtpService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailOtpServiceTest {
    @Mock private EmailOtpRepository otpRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock private EmailOtpDeliveryService deliveryService;
    @InjectMocks private EmailOtpService service;

    @Test
    void verifyAcceptsMatchingUnexpiredCodeAndConsumesChallenge() {
        EmailOtpEntity challenge = EmailOtpEntity.builder().email("cashier@example.com").purpose("REGISTER")
                .codeHash("hashed").expiresAt(Instant.now().plusSeconds(120)).attemptCount(0).build();
        when(otpRepository.findByEmailAndPurpose("cashier@example.com", "REGISTER")).thenReturn(Optional.of(challenge));
        when(passwordEncoder.matches("123456", "hashed")).thenReturn(true);

        assertDoesNotThrow(() -> service.verify("cashier@example.com", "REGISTER", " 123456 "));
        verify(otpRepository).delete(challenge);
        verify(otpRepository, never()).save(any());
    }

    @Test
    void verifyRejectsWrongCodeAndCountsAttempt() {
        EmailOtpEntity challenge = EmailOtpEntity.builder().email("cashier@example.com").purpose("REGISTER")
                .codeHash("hashed").expiresAt(Instant.now().plusSeconds(120)).attemptCount(0).build();
        when(otpRepository.findByEmailAndPurpose("cashier@example.com", "REGISTER")).thenReturn(Optional.of(challenge));
        when(passwordEncoder.matches("000000", "hashed")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.verify("cashier@example.com", "REGISTER", "000000"));
        assertEquals(1, challenge.getAttemptCount());
        verify(otpRepository).save(challenge);
        verify(otpRepository, never()).delete(challenge);
    }

    @Test
    void verifyDeletesExpiredChallenge() {
        EmailOtpEntity challenge = EmailOtpEntity.builder().email("cashier@example.com").purpose("REGISTER")
                .codeHash("hashed").expiresAt(Instant.now().minusSeconds(1)).attemptCount(0).build();
        when(otpRepository.findByEmailAndPurpose("cashier@example.com", "REGISTER")).thenReturn(Optional.of(challenge));

        assertThrows(BusinessException.class, () -> service.verify("cashier@example.com", "REGISTER", "123456"));
        verify(otpRepository).delete(challenge);
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }
}
