package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.entity.EmailOtpEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.repository.EmailOtpRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class EmailOtpService {
    private static final Duration OTP_LIFETIME = Duration.ofMinutes(10);
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(30);
    private static final int MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmailOtpRepository otpRepository;
    private final PasswordEncoder passwordEncoder;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final EmailOtpDeliveryService emailOtpDeliveryService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GmailWebhookRelayService gmailWebhookRelayService;

    @Value("${app.mail.from:}")
    private String fromAddress;

    @Transactional
    public void send(String email, String purpose) {
        if (email == null || email.length() > 254
                || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessException("Enter a valid email address");
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        boolean smtpConfigured = mailSender != null && fromAddress != null && !fromAddress.isBlank();
        boolean webhookConfigured = gmailWebhookRelayService != null && gmailWebhookRelayService.isConfigured();
        if (!smtpConfigured && !webhookConfigured) {
            throw new BusinessException("Email OTP is unavailable because email delivery is not configured.");
        }

        Instant now = Instant.now();
        otpRepository.findByEmailAndPurpose(email, purpose).ifPresent(existing -> {
            if (existing.getCreatedAt().plus(SEND_COOLDOWN).isAfter(now)) {
                throw new BusinessException("Wait 30 seconds before requesting another code");
            }
        });

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        EmailOtpEntity challenge = EmailOtpEntity.builder()
                .email(email)
                .purpose(purpose)
                .codeHash(passwordEncoder.encode(code))
                .createdAt(now)
                .expiresAt(now.plus(OTP_LIFETIME))
                .attemptCount(0)
                .build();
        otpRepository.deleteByEmailAndPurpose(email, purpose);
        otpRepository.save(challenge);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("OTP delivery requires an active database transaction");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                emailOtpDeliveryService.deliver(email, purpose, code);
            }
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void verify(String email, String purpose, String submittedCode) {
        EmailOtpEntity challenge = otpRepository.findByEmailAndPurpose(email, purpose)
                .orElseThrow(() -> new BusinessException("The code is invalid or has expired"));
        Instant now = Instant.now();
        if (!challenge.getExpiresAt().isAfter(now) || challenge.getAttemptCount() >= MAX_ATTEMPTS) {
            otpRepository.delete(challenge);
            throw new BusinessException("The code is invalid or has expired");
        }
        if (submittedCode == null || !passwordEncoder.matches(submittedCode.trim(), challenge.getCodeHash())) {
            challenge.setAttemptCount(challenge.getAttemptCount() + 1);
            otpRepository.save(challenge);
            throw new BusinessException("The code is invalid or has expired");
        }
        otpRepository.delete(challenge);
    }
}
