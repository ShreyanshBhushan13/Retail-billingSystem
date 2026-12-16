package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.repository.EmailOtpRepository;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailOtpDeliveryService {
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final EmailOtpRepository otpRepository;
    private final PlatformTransactionManager transactionManager;
    private final GmailWebhookRelayService gmailWebhookRelayService;

    @Value("${app.mail.from:}")
    private String fromAddress;

    public void deliver(String email, String purpose, String code) {
        try {
            boolean webhookConfigured = gmailWebhookRelayService != null && gmailWebhookRelayService.isConfigured();
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (!webhookConfigured && (mailSender == null || fromAddress == null || fromAddress.isBlank())) {
                throw new IllegalStateException("Email sender is not configured");
            }

            boolean passwordReset = "RESET_PASSWORD".equals(purpose);
            boolean userDeletion = "DELETE_CASHIER".equals(purpose);
            String subject = passwordReset
                    ? "Your HisabKitab app password reset code"
                    : userDeletion ? "Confirm a HisabKitab team member removal"
                    : "Your HisabKitab email verification code";
            String heading = passwordReset ? "Reset your HisabKitab app password"
                    : userDeletion ? "Confirm team member removal" : "Verify your email address";
            String instruction = passwordReset
                    ? "Use this one-time code to reset your HisabKitab app password. This does not change your Google or email account password."
                    : userDeletion ? "Use this one-time code to confirm that you want to remove a team member from your HisabKitab store."
                    : "Use this one-time code to verify your email address and continue setting up your HisabKitab account.";
            String plainText = "HisabKitab\n\n" + heading + "\n\n" + instruction
                    + "\n\nYour verification code: " + code
                    + "\n\nThis code expires in 10 minutes. Never share it with anyone."
                    + " If you did not request this code, you can safely ignore this email.\n\nHisabKitab Account Security";
            String htmlText = """
                    <!doctype html>
                    <html><body style="margin:0;padding:24px;background:#f3f5f9;font-family:Arial,Helvetica,sans-serif;color:#243247">
                      <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:600px;margin:0 auto;background:#ffffff;border:1px solid #e1e6ef;border-radius:12px;overflow:hidden">
                        <tr><td style="height:5px;background:#f97316;font-size:0;line-height:0">&nbsp;</td></tr>
                        <tr><td style="padding:24px 32px 8px;text-align:center">
                          <img src="cid:hisabkitabLogo" alt="HisabKitab" width="220" style="display:block;width:220px;max-width:100%;height:auto;margin:0 auto 8px;border:0" />
                          <div style="font-size:13px;color:#68778d">Smart Billing. Smarter Business.</div>
                        </td></tr>
                        <tr><td style="padding:22px 32px 30px">
                          <h1 style="margin:0 0 14px;font-size:22px;line-height:1.35;color:#10264b">{{heading}}</h1>
                          <p style="margin:0 0 22px;font-size:15px;line-height:1.65;color:#536176">{{instruction}}</p>
                          <div style="padding:18px 16px;background:#f3f6fb;border:1px solid #e1e8f2;border-radius:10px;text-align:center">
                            <div style="font-size:12px;font-weight:700;letter-spacing:1.2px;color:#68778d;text-transform:uppercase">Your verification code</div>
                            <div style="margin-top:9px;font-size:32px;font-weight:700;letter-spacing:8px;color:#10264b">{{code}}</div>
                          </div>
                          <p style="margin:18px 0 0;font-size:14px;line-height:1.6;color:#536176"><strong>This code expires in 10 minutes.</strong> Enter it only in the HisabKitab app.</p>
                          <div style="margin-top:20px;padding:14px 16px;background:#fff8ef;border-left:3px solid #f97316;border-radius:4px;font-size:13px;line-height:1.6;color:#654b35">
                            For your security, never share this code. HisabKitab support will never ask you for it. If you did not request it, ignore this email; no action is needed.
                          </div>
                        </td></tr>
                        <tr><td style="padding:16px 32px;border-top:1px solid #edf0f5;text-align:center;font-size:12px;line-height:1.5;color:#8792a3">This is an automated account security message. Please do not reply.</td></tr>
                      </table>
                    </body></html>
                    """.replace("{{heading}}", heading)
                    .replace("{{instruction}}", instruction)
                    .replace("{{code}}", code);

            if (webhookConfigured) {
                gmailWebhookRelayService.sendEmail(email, subject, plainText, htmlText);
                log.info("Sent {} verification code email through Gmail HTTPS relay", purpose);
                return;
            }
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress, "HisabKitab");
            helper.setTo(email);
            helper.setSubject(subject);
            helper.setText(plainText, htmlText);
            helper.addInline("hisabkitabLogo", new ClassPathResource("static/hisabkitab-logo.png"), "image/png");
            mailSender.send(message);
            log.info("Sent {} verification code email through the configured SMTP service", purpose);
        } catch (Exception exception) {
            TransactionTemplate cleanupTransaction = new TransactionTemplate(transactionManager);
            cleanupTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            cleanupTransaction.executeWithoutResult(status -> otpRepository.deleteByEmailAndPurpose(email, purpose));
            Throwable rootCause = exception;
            while (rootCause.getCause() != null) rootCause = rootCause.getCause();
            String reason = rootCause.getMessage();
            if (reason != null) {
                reason = reason.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "[email]");
            }
            log.error("Could not send {} email verification code ({}): {}", purpose,
                    rootCause.getClass().getSimpleName(), reason == null ? "no provider details" : reason);
            throw new BusinessException("Could not deliver the verification email. Check the email service configuration and try again.");
        }
    }
}
