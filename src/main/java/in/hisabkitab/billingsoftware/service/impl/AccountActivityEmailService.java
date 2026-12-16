package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.io.UserResponse;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
@Slf4j
public class AccountActivityEmailService {
    private static final ZoneId INDIA_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter ACTIVITY_TIME = DateTimeFormatter
            .ofPattern("dd MMM yyyy 'at' hh:mm a z", Locale.ENGLISH);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final TaskExecutor mailExecutor;
    private final GmailWebhookRelayService gmailWebhookRelayService;

    public AccountActivityEmailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                                       @Qualifier("otpMailExecutor") TaskExecutor mailExecutor,
                                       GmailWebhookRelayService gmailWebhookRelayService) {
        this.mailSenderProvider = mailSenderProvider;
        this.mailExecutor = mailExecutor;
        this.gmailWebhookRelayService = gmailWebhookRelayService;
    }

    @Value("${app.mail.from:}")
    private String fromAddress;

    public void sendSignInAlert(String email, String storeName, String role) {
        String securityNote = "ROLE_USER".equals(role)
                ? "If this was you, no action is needed. If you do not recognize this activity, change your HisabKitab password and contact your store administrator."
                : "If this was you, no action is needed. If you do not recognize this activity, change your HisabKitab password and contact HisabKitab support.";
        enqueue(email, "New sign-in to your HisabKitab account", "New sign-in detected",
                "A successful sign-in to your HisabKitab account was completed.",
                storeName, role, securityNote);
    }

    public void sendRegistrationAlert(UserResponse account) {
        if (account == null) return;
        boolean cashier = "ROLE_USER".equals(account.getRole());
        enqueue(account.getEmail(), cashier ? "Your HisabKitab team account is ready" : "Your HisabKitab store is ready",
                cashier ? "Your team account is ready" : "Welcome to HisabKitab",
                cashier ? "A HisabKitab team account was created for you. You can now sign in to your store."
                        : "Your HisabKitab account and store registration completed successfully.",
                account.getShopName(), account.getRole(),
                cashier ? "If you were not expecting this team account, contact your store administrator."
                        : "If you did not create this account, contact HisabKitab support.");
    }

    private void enqueue(String email, String subject, String heading, String message,
                         String storeName, String role, String securityNote) {
        if (email == null || email.isBlank()) return;
        try {
            mailExecutor.execute(() -> deliver(email.trim(), subject, heading, message,
                    storeName, role, securityNote));
        } catch (RuntimeException exception) {
            log.warn("Could not queue account activity email ({}); authentication will continue",
                    exception.getClass().getSimpleName());
        }
    }

    private void deliver(String email, String subject, String heading, String message,
                         String storeName, String role, String securityNote) {
        try {
            boolean webhookConfigured = gmailWebhookRelayService != null && gmailWebhookRelayService.isConfigured();
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (!webhookConfigured && (mailSender == null || fromAddress == null || fromAddress.isBlank())) {
                log.warn("Account activity email skipped: configure SMTP or GMAIL_WEBHOOK_URL in the environment");
                return;
            }

            String activityTime = ACTIVITY_TIME.format(ZonedDateTime.now(INDIA_ZONE));
            String plainText = "HisabKitab Account Security\n\n" + heading + "\n\n" + message
                    + "\n\nAccount: " + email
                    + (hasText(storeName) ? "\nStore: " + storeName : "")
                    + (hasText(role) ? "\nAccount type: " + role.replace("ROLE_", "").toLowerCase(Locale.ROOT) : "")
                    + "\nTime: " + activityTime
                    + "\n\n" + securityNote
                    + "\n\nThis is an automated account security message. Please do not reply.";

            String htmlText = """
                    <!doctype html><html><body style="margin:0;padding:24px;background:#f3f5f9;font-family:Arial,Helvetica,sans-serif;color:#243247">
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr><td align="center">
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#fff;border:1px solid #e1e6ef;border-radius:12px;overflow:hidden">
                    <tr><td style="height:5px;background:#f97316;font-size:0;line-height:0">&nbsp;</td></tr>
                    <tr><td style="padding:22px 28px 8px;text-align:center"><img src="cid:hisabkitabLogo" alt="HisabKitab" width="190" height="54" style="display:block;width:190px;height:54px;object-fit:contain;margin:0 auto"></td></tr>
                    <tr><td style="padding:18px 28px 26px">
                    <h1 style="margin:0 0 12px;font-size:22px;line-height:1.35;color:#10264b">{{heading}}</h1>
                    <p style="margin:0 0 18px;font-size:15px;line-height:1.6;color:#536176">{{message}}</p>
                    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border:1px solid #e1e8f2;border-radius:9px;background:#f8fafc;font-size:14px;line-height:1.6;color:#536176">
                    <tr><td style="padding:13px 15px"><strong style="color:#10264b">Account</strong><br>{{email}}</td></tr>
                    {{storeRow}}{{roleRow}}
                    <tr><td style="padding:10px 15px;border-top:1px solid #e1e8f2"><strong style="color:#10264b">Time</strong><br>{{time}}</td></tr>
                    </table>
                    <div style="margin-top:18px;padding:13px 15px;background:#fff8ef;border-left:3px solid #f97316;border-radius:4px;font-size:13px;line-height:1.6;color:#654b35">{{securityNote}}</div>
                    </td></tr>
                    <tr><td style="padding:15px 28px;border-top:1px solid #edf0f5;text-align:center;font-size:12px;line-height:1.5;color:#8792a3">Automated account security notification from HisabKitab. Please do not reply.</td></tr>
                    </table></td></tr></table></body></html>
                    """.replace("{{heading}}", escape(heading))
                    .replace("{{message}}", escape(message))
                    .replace("{{email}}", escape(email))
                    .replace("{{storeRow}}", hasText(storeName) ? detailRow("Store", storeName) : "")
                    .replace("{{roleRow}}", hasText(role) ? detailRow("Account type", role.replace("ROLE_", "").toLowerCase(Locale.ROOT)) : "")
                    .replace("{{time}}", escape(activityTime))
                    .replace("{{securityNote}}", escape(securityNote));

            if (webhookConfigured) {
                gmailWebhookRelayService.sendEmail(email, subject, plainText, htmlText);
                log.info("Sent account activity email via Gmail HTTPS relay ({})", heading);
                return;
            }
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress, "HisabKitab");
            helper.setTo(email);
            helper.setSubject(subject);
            helper.setText(plainText, htmlText);
            helper.addInline("hisabkitabLogo", new ClassPathResource("static/hisabkitab-logo.png"), "image/png");
            mailSender.send(mimeMessage);
            log.info("Sent account activity email ({})", heading);
        } catch (Exception exception) {
            log.warn("Could not send account activity email; check SMTP settings and provider logs", exception);
        }
    }

    private String detailRow(String label, String value) {
        return "<tr><td style='padding:10px 15px;border-top:1px solid #e1e8f2'><strong style='color:#10264b'>"
                + escape(label) + "</strong><br>" + escape(value) + "</td></tr>";
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
