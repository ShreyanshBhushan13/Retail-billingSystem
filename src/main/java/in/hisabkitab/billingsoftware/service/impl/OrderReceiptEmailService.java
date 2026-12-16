package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.OrderItemEntity;
import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import in.hisabkitab.billingsoftware.service.StoreSettingsService;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderReceiptEmailService {
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final OrderEntityRepository orderRepository;
    private final StoreSettingsService storeSettingsService;
    private final GmailWebhookRelayService gmailWebhookRelayService;

    @Value("${app.mail.from:}")
    private String fromAddress;

    @Transactional(readOnly = true)
    public void sendCompletedOrderReceipt(String orderId) {
        String storeId = StoreContext.getStoreId();
        OrderEntity order = orderRepository.findByOrderIdAndStoreId(orderId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found: " + orderId));
        String recipient = order.getCustomerEmail();
        if (recipient == null || !recipient.matches("(?i)^[a-z0-9.]+(?:\\+[a-z0-9._-]+)?@gmail\\.com$")) {
            throw new BusinessException("This bill does not have a valid customer Gmail address");
        }
        if (order.getPaymentDetails() == null
                || order.getPaymentDetails().getStatus() != PaymentDetails.PaymentStatus.COMPLETED) {
            throw new BusinessException("The receipt will be emailed after payment is complete");
        }

        boolean webhookConfigured = gmailWebhookRelayService != null && gmailWebhookRelayService.isConfigured();
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (!webhookConfigured && (mailSender == null || fromAddress == null || fromAddress.isBlank())) {
            throw new BusinessException("Receipt email is temporarily unavailable. You can print the receipt or retry shortly.");
        }

        var store = storeSettingsService.getSettingsForStore(storeId);
        String shopName = store.getShopName() == null || store.getShopName().isBlank()
                ? "HisabKitab Store" : store.getShopName().trim();
        String subject = "Your HisabKitab receipt | Order " + order.getOrderId();
        String plainText = buildPlainText(order, store, shopName);
        String htmlText = buildHtml(order, store, shopName);

        try {
            if (webhookConfigured) {
                String storeLogoUrl = store.getLogoUrl();
                String relayHtml = htmlText;
                if (storeLogoUrl != null && storeLogoUrl.startsWith("https://")
                        && !storeLogoUrl.contains("localhost") && !storeLogoUrl.contains("127.0.0.1")) {
                    relayHtml = relayHtml.replace("cid:storeLogo", storeLogoUrl);
                }
                gmailWebhookRelayService.sendEmail(recipient, subject, plainText, relayHtml);
                log.info("Sent receipt email for order {} via Gmail HTTPS relay", order.getOrderId());
                return;
            }
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress, "HisabKitab");
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(plainText, htmlText);
            Resource storeLogo = resolveStoreLogo(store);
            helper.addInline("storeLogo", storeLogo, resolveStoreLogoContentType(storeLogo));
            helper.addInline("hisabkitabLogo", new ClassPathResource("static/hisabkitab-logo.png"), "image/png");
            mailSender.send(message);
            log.info("Sent receipt email for order {}", order.getOrderId());
        } catch (Exception exception) {
            Throwable rootCause = exception;
            while (rootCause.getCause() != null && rootCause.getCause() != rootCause) {
                rootCause = rootCause.getCause();
            }
            String diagnostic = rootCause.getMessage() == null ? "no provider details"
                    : rootCause.getMessage()
                            .replaceAll("(?i)[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}", "[email]")
                            .replaceAll("(?i)(password|secret|authorization)\\s*[:=]\\s*\\S+", "$1=[redacted]");
            log.error("Could not send receipt email for order {} ({}): {}", order.getOrderId(),
                    rootCause.getClass().getSimpleName(), diagnostic);
            throw new BusinessException("Bill completed, but the receipt email could not be sent right now. Tap 'Retry email' to try again.");
        }
    }

    private String buildPlainText(OrderEntity order, StoreSettingsEntity store, String shopName) {
        StringBuilder body = new StringBuilder(shopName).append("\n");
        if (store.getAddress() != null && !store.getAddress().isBlank()) body.append(store.getAddress()).append("\n");
        if (store.getPhone() != null && !store.getPhone().isBlank()) body.append("Phone: ").append(store.getPhone()).append("\n");
        if (store.getEmail() != null && !store.getEmail().isBlank()) body.append("Email: ").append(store.getEmail()).append("\n");
        body.append("\nReceipt: ").append(order.getOrderId()).append("\n");
        if (order.getCreatedAt() != null) body.append(order.getCreatedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))).append("\n");
        body.append("Customer: ").append(order.getCustomerName() == null ? "Walk-in customer" : order.getCustomerName()).append("\n");
        if (order.getPhoneNumber() != null && !order.getPhoneNumber().isBlank()) body.append("Mobile: ").append(order.getPhoneNumber()).append("\n");
        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) body.append("Email: ").append(order.getCustomerEmail()).append("\n");
        if (order.getCashierName() != null && !order.getCashierName().isBlank()) body.append("Served by: ").append(order.getCashierName()).append("\n");
        body.append("\nITEMS\n");
        for (OrderItemEntity item : order.getItems()) {
            double price = item.getPrice() == null ? 0 : item.getPrice();
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            double lineDiscount = item.getLineDiscountAmount() == null ? 0 : item.getLineDiscountAmount();
            body.append(item.getName()).append(" x ").append(quantity)
                    .append(item.getUnitLabel() == null || item.getUnitLabel().isBlank() ? "" : " " + item.getUnitLabel())
                    .append("  ").append(money(Math.max(0, price * quantity - lineDiscount)))
                    .append(" ( ").append(money(price)).append(" each");
            if (item.getGstRate() != null && item.getGstRate() > 0) body.append(", ").append(item.getGstRate()).append("% GST");
            if (item.getHsnCode() != null && !item.getHsnCode().isBlank()) body.append(", HSN ").append(item.getHsnCode());
            if (lineDiscount > 0) body.append(", discount ").append(money(lineDiscount));
            body.append(" )\n");
        }
        double totalDiscount = order.getDiscountAmount() == null ? 0 : order.getDiscountAmount();
        double pointValue = store.getLoyaltyPointValue() == null ? 1 : store.getLoyaltyPointValue();
        int redeemed = order.getLoyaltyPointsRedeemed() == null ? 0 : order.getLoyaltyPointsRedeemed();
        double loyaltyDiscount = Math.min(totalDiscount, redeemed * pointValue);
        double promoDiscount = Math.max(0, totalDiscount - loyaltyDiscount);
        body.append("\nSubtotal: ").append(money(order.getSubtotal()));
        if (promoDiscount > 0) body.append("\nCoupon discount").append(order.getPromoCode() == null ? "" : " (" + order.getPromoCode() + ")").append(": ").append(money(promoDiscount));
        if (loyaltyDiscount > 0) body.append("\nLoyalty redeemed (").append(redeemed).append(" points): ").append(money(loyaltyDiscount));
        body.append("\nGST: ").append(money(order.getTax()));
        double roundOff = order.getRoundOffAmount() == null ? 0 : order.getRoundOffAmount();
        if (Math.abs(roundOff) > 0.001) body.append("\nRound off: ").append(roundOff >= 0 ? "+" : "-").append(money(Math.abs(roundOff)));
        body.append("\nTotal paid: ").append(money(order.getGrandTotal()))
                .append("\nPayment: ").append(order.getPaymentMethod() == null ? "" : order.getPaymentMethod().name().replace('_', ' '));
        PaymentDetails payment = order.getPaymentDetails();
        if (payment != null && order.getPaymentMethod() == in.hisabkitab.billingsoftware.io.PaymentMethod.SPLIT) {
            body.append("\nCash: ").append(money(payment.getCashAmount())).append("\nUPI: ").append(money(payment.getUpiAmount()));
        }
        if (payment != null && payment.getCashTendered() != null && payment.getCashTendered() > 0) {
            body.append("\nCash received: ").append(money(payment.getCashTendered()));
            if (payment.getChangeReturned() != null && payment.getChangeReturned() > 0) body.append("\nChange: ").append(money(payment.getChangeReturned()));
        }
        if (order.getLoyaltyPointsEarned() != null && order.getLoyaltyPointsEarned() > 0) body.append("\nLoyalty points earned: ").append(order.getLoyaltyPointsEarned());
        body.append("\n\n").append(store.getReceiptFooter() == null || store.getReceiptFooter().isBlank()
                ? "Thank you for shopping with us!" : store.getReceiptFooter());
        return body.toString();
    }

    private String buildHtml(OrderEntity order, StoreSettingsEntity store, String shopName) {
        StringBuilder items = new StringBuilder();
        for (OrderItemEntity item : order.getItems()) {
            double price = item.getPrice() == null ? 0 : item.getPrice();
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            double lineDiscount = item.getLineDiscountAmount() == null ? 0 : item.getLineDiscountAmount();
            double total = Math.max(0, price * quantity - lineDiscount);
            StringBuilder meta = new StringBuilder(money(price)).append(" each");
            if (item.getGstRate() != null && item.getGstRate() > 0) meta.append(" · ").append(item.getGstRate()).append("% GST");
            if (item.getHsnCode() != null && !item.getHsnCode().isBlank()) meta.append(" · HSN ").append(escape(item.getHsnCode()));
            if (lineDiscount > 0) meta.append(" · -").append(money(lineDiscount)).append(" off");
            items.append("<tr><td style='padding:10px;border-bottom:1px solid #e8edf4'><strong style='display:block;color:#172b4d'>")
                    .append(escape(item.getName())).append("</strong><small style='display:block;margin-top:3px;color:#718096'>")
                    .append(meta).append("</small></td><td style='padding:10px 8px;border-bottom:1px solid #e8edf4;text-align:center'>")
                    .append(quantity).append(item.getUnitLabel() == null || item.getUnitLabel().isBlank() ? "" : " " + escape(item.getUnitLabel()))
                    .append("</td><td style='padding:10px;border-bottom:1px solid #e8edf4;text-align:right;font-weight:700'>")
                    .append(money(total)).append("</td></tr>");
        }

        String date = order.getCreatedAt() == null ? "" : order.getCreatedAt().format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"));
        StringBuilder contact = new StringBuilder();
        appendContact(contact, store.getAddress());
        appendContact(contact, store.getPhone());
        appendContact(contact, store.getEmail());

        List<String[]> detailFields = new ArrayList<>();
        detailFields.add(new String[]{"Receipt #", order.getOrderId()});
        detailFields.add(new String[]{"Date & Time", date});
        detailFields.add(new String[]{"Customer", (order.getCustomerName() == null ? "Walk-in customer" : order.getCustomerName())
                + (order.getPhoneNumber() == null || order.getPhoneNumber().isBlank() ? "" : " (" + order.getPhoneNumber() + ")")});
        if (order.getCustomerEmail() != null && !order.getCustomerEmail().isBlank()) detailFields.add(new String[]{"Email", order.getCustomerEmail()});
        if (order.getCashierName() != null && !order.getCashierName().isBlank()) detailFields.add(new String[]{"Served by", order.getCashierName()});
        StringBuilder details = new StringBuilder();
        for (int i = 0; i < detailFields.size(); i += 2) {
            details.append("<tr>");
            appendHtmlDetail(details, detailFields.get(i)[0], detailFields.get(i)[1]);
            if (i + 1 < detailFields.size()) appendHtmlDetail(details, detailFields.get(i + 1)[0], detailFields.get(i + 1)[1]);
            details.append("</tr>");
        }

        double totalDiscount = order.getDiscountAmount() == null ? 0 : order.getDiscountAmount();
        double pointValue = store.getLoyaltyPointValue() == null ? 1 : store.getLoyaltyPointValue();
        int redeemed = order.getLoyaltyPointsRedeemed() == null ? 0 : order.getLoyaltyPointsRedeemed();
        double loyaltyDiscount = Math.min(totalDiscount, redeemed * pointValue);
        double promoDiscount = Math.max(0, totalDiscount - loyaltyDiscount);
        StringBuilder totals = new StringBuilder();
        appendHtmlTotal(totals, "Subtotal", money(order.getSubtotal()), "");
        if (promoDiscount > 0) appendHtmlTotal(totals, "Coupon discount" + (order.getPromoCode() == null ? "" : " (" + escape(order.getPromoCode()) + ")"), money(promoDiscount), "color:#15803d");
        if (loyaltyDiscount > 0) appendHtmlTotal(totals, "Loyalty redeemed (" + redeemed + " points)", money(loyaltyDiscount), "color:#15803d");
        appendHtmlTotal(totals, "GST", money(order.getTax()), "");
        double roundOff = order.getRoundOffAmount() == null ? 0 : order.getRoundOffAmount();
        if (Math.abs(roundOff) > 0.001) appendHtmlTotal(totals, "Round off", (roundOff >= 0 ? "+" : "-") + money(Math.abs(roundOff)), "");

        PaymentDetails payment = order.getPaymentDetails();
        StringBuilder paymentNotes = new StringBuilder();
        if (payment != null && order.getPaymentMethod() == in.hisabkitab.billingsoftware.io.PaymentMethod.SPLIT) {
            appendHtmlTotal(paymentNotes, "Cash", money(payment.getCashAmount()), "");
            appendHtmlTotal(paymentNotes, "UPI", money(payment.getUpiAmount()), "");
        }
        if (payment != null && payment.getCashTendered() != null && payment.getCashTendered() > 0) {
            appendHtmlTotal(paymentNotes, "Cash received", money(payment.getCashTendered()), "");
            if (payment.getChangeReturned() != null && payment.getChangeReturned() > 0) appendHtmlTotal(paymentNotes, "Change returned", money(payment.getChangeReturned()), "");
        }
        if (payment != null && payment.getRazorpayOrderId() != null && !payment.getRazorpayOrderId().isBlank()) appendHtmlTotal(paymentNotes, "Payment ref", payment.getRazorpayOrderId(), "");
        if (payment != null && payment.getRazorpayPaymentId() != null && !payment.getRazorpayPaymentId().isBlank()) appendHtmlTotal(paymentNotes, "Transaction ID", payment.getRazorpayPaymentId(), "");
        String loyaltyEarned = order.getLoyaltyPointsEarned() != null && order.getLoyaltyPointsEarned() > 0
                ? "You earned " + order.getLoyaltyPointsEarned() + " loyalty points." : "";
        String paymentMethod = order.getPaymentMethod() == null ? "" : order.getPaymentMethod().name().replace('_', ' ');
        String storeLine = store.getTagline() == null ? "" : store.getTagline().trim();
        if (store.getGstin() != null && !store.getGstin().isBlank()) {
            storeLine = storeLine.isBlank() ? "GSTIN: " + store.getGstin() : storeLine + " | GSTIN: " + store.getGstin();
        }

        return """
                <!doctype html><html><body style="margin:0;padding:16px 8px;background:#f3f5f9;font-family:Arial,Helvetica,sans-serif;color:#202633">
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr><td align="center">
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:400px;background:#fff;border:1px solid #e5e7eb;border-radius:10px;overflow:hidden">
                <tr><td style="padding:14px 16px 10px">
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr>
                <td width="48" valign="top"><img src="cid:storeLogo" alt="{{shop}} logo" width="40" height="40" style="display:block;width:40px;height:40px;object-fit:cover;border:1px solid #e2e8f0;border-radius:10px"></td>
                <td valign="middle" style="padding-left:8px"><div style="font-size:17px;font-weight:800;line-height:1.15;color:#0f172a">{{shop}}</div><div style="padding-top:3px;font-size:11px;color:#64748b">{{storeLine}}</div></td>
                <td align="right" valign="top"><span style="display:inline-block;padding:4px 8px;border:1px solid #bfdbfe;border-radius:14px;background:#eff6ff;color:#1d4ed8;font-size:9px;font-weight:bold;white-space:nowrap">TAX INVOICE</span></td>
                </tr></table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:10px;padding:7px 9px;border:1px solid #e2e8f0;border-radius:8px;background:#f8fafc;color:#334155;font-size:10px;line-height:1.6"><tr><td>{{contact}}</td></tr></table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:10px;color:#0f172a;font-size:10px;line-height:1.35">{{details}}</table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:10px;border-collapse:collapse;font-size:10px">
                <thead><tr style="color:#64748b;font-size:9px;font-weight:bold;text-transform:uppercase"><th align="left" style="padding:6px 0;border-bottom:1px solid #cbd5e1">Item</th><th align="center" style="padding:6px 4px;border-bottom:1px solid #cbd5e1">Qty</th><th align="right" style="padding:6px 0;border-bottom:1px solid #cbd5e1">Amount</th></tr></thead>
                <tbody>{{items}}</tbody></table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:8px;border-collapse:collapse;color:#475569;font-size:11px">{{totals}}
                <tr><td style="padding:8px 0 2px;border-top:1px solid #dbe3ef;font-size:15px;font-weight:bold;color:#111827">Total Paid</td><td align="right" style="padding:8px 0 2px;border-top:1px solid #dbe3ef;font-size:17px;font-weight:bold;color:#111827">{{total}}</td></tr></table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:8px;padding:8px 10px;border-radius:8px;background:#f1f3f5;color:#475569;font-size:10px"><tr><td>Payment Mode</td><td align="right" style="font-weight:bold;color:#111827">{{payment}}</td></tr></table>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-top:4px;color:#64748b;font-size:10px">{{paymentNotes}}</table>
                <div style="margin-top:8px;text-align:center;color:#15803d;font-size:10px;font-weight:bold">{{loyaltyEarned}}</div>
                <div style="margin-top:10px;padding-top:8px;border-top:1px dashed #cbd5e1;text-align:center;color:#0f172a;font-size:10px;line-height:1.6"><strong>{{footer}}</strong><br><span style="color:#64748b">Please visit again &nbsp; · &nbsp; Powered by</span> <img src="cid:hisabkitabLogo" alt="HisabKitab" width="92" height="26" style="display:inline-block;width:92px;height:26px;object-fit:contain;vertical-align:middle;margin-left:4px"></div>
                </td></tr></table></td></tr></table></body></html>
                """.replace("{{shop}}", escape(shopName))
                .replace("{{storeLine}}", escape(storeLine))
                .replace("{{contact}}", escape(contact.toString()))
                .replace("{{details}}", details.toString())
                .replace("{{items}}", items.toString())
                .replace("{{totals}}", totals.toString())
                .replace("{{total}}", money(order.getGrandTotal()))
                .replace("{{payment}}", escape(paymentMethod))
                .replace("{{paymentNotes}}", paymentNotes.toString())
                .replace("{{loyaltyEarned}}", escape(loyaltyEarned))
                .replace("{{footer}}", escape(store.getReceiptFooter() == null || store.getReceiptFooter().isBlank()
                        ? "Thank you for shopping with us!" : store.getReceiptFooter()));
    }

    private void appendContact(StringBuilder contact, String value) {
        if (value == null || value.isBlank()) return;
        if (contact.length() > 0) contact.append(" | ");
        contact.append(value.trim());
    }

    private void appendHtmlDetail(StringBuilder html, String label, String value) {
        html.append("<td width='50%' valign='top' style='padding:4px 8px 3px 0;overflow-wrap:anywhere'>")
                .append("<span style='display:block;color:#64748b;font-size:9px;font-weight:700;text-transform:uppercase'>")
                .append(escape(label)).append("</span><strong style='display:block;margin-top:2px;color:#0f172a;font-size:10px;font-weight:700;overflow-wrap:anywhere'>")
                .append(escape(value)).append("</strong></td>");
    }

    private void appendHtmlTotal(StringBuilder html, String label, String value, String style) {
        html.append("<tr><td style='padding:5px 0'>").append(escape(label))
                .append("</td><td style='padding:5px 0;text-align:right;").append(style).append("'>")
                .append(escape(value)).append("</td></tr>");
    }

    private Resource resolveStoreLogo(StoreSettingsEntity store) {
        String logoUrl = store.getLogoUrl();
        if (logoUrl != null && !logoUrl.isBlank()) {
            String fileName = logoUrl.substring(logoUrl.lastIndexOf('/') + 1).split("[?#]", 2)[0];
            Path uploadRoot = Paths.get("uploads", store.getStoreId()).toAbsolutePath().normalize();
            Path logoPath = uploadRoot.resolve(fileName).normalize();
            if (logoPath.startsWith(uploadRoot) && Files.isRegularFile(logoPath)) {
                return new FileSystemResource(logoPath);
            }
        }
        return new ClassPathResource("static/default-store-logo.png");
    }

    private String resolveStoreLogoContentType(Resource logo) {
        try {
            if (logo instanceof FileSystemResource fileResource) {
                String detected = Files.probeContentType(fileResource.getFile().toPath());
                if (detected != null && detected.startsWith("image/")) return detected;
            }
        } catch (Exception ignored) {
            // Use the known fallback logo media type.
        }
        return "image/png";
    }
    private String money(Number amount) {
        return String.format(Locale.ROOT, "\u20B9%.2f", amount == null ? 0 : amount.doubleValue());
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
