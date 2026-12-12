package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.CashShiftEntity;
import in.hisabkitab.billingsoftware.entity.OrderEntity;
import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.PaymentDetails;
import in.hisabkitab.billingsoftware.repository.CashShiftRepository;
import in.hisabkitab.billingsoftware.repository.OrderEntityRepository;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CashShiftService {

    private final CashShiftRepository cashShiftRepository;
    private final OrderEntityRepository orderEntityRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final GeminiService geminiService;

    @Transactional(readOnly = true)
    public CashShiftEntity getCurrentShift(String loginId) {
        String storeId = StoreContext.getStoreId();
        CashShiftEntity open = cashShiftRepository
                .findFirstByStoreIdAndCashierEmailIgnoreCaseAndStatusOrderByOpenedAtDesc(storeId, loginId, "OPEN")
                .orElse(null);
        if (open == null) {
            return null;
        }
        ShiftTotals totals = computeTotalsSince(storeId, loginId, open.getOpenedAt());
        open.setCashSales(totals.cashSales());
        open.setUpiSales(totals.upiSales());
        open.setCashRefunds(totals.cashRefunds());
        open.setOrderCount(totals.orderCount());
        open.setExpectedCash(roundTwo(open.getOpeningCash() + totals.cashSales() - totals.cashRefunds()));
        return open;
    }

    @Transactional
    public CashShiftEntity openShift(String loginId, Double openingCash, String notes) {
        String storeId = StoreContext.getStoreId();
        cashShiftRepository
                .findFirstByStoreIdAndCashierEmailIgnoreCaseAndStatusOrderByOpenedAtDesc(storeId, loginId, "OPEN")
                .ifPresent(existing -> {
                    throw new BusinessException("You already have an open cash shift (" + existing.getShiftId() + "). Close it before opening a new one.");
                });

        double cleanOpening = openingCash != null ? roundTwo(openingCash) : 0.0;
        if (cleanOpening < 0) {
            throw new BusinessException("Opening cash cannot be negative");
        }
        String cashierName = userRepository.findByEmailIgnoreCase(loginId)
                .map(UserEntity::getName)
                .orElse(loginId);

        CashShiftEntity shift = CashShiftEntity.builder()
                .storeId(storeId)
                .cashierEmail(loginId)
                .cashierName(cashierName)
                .status("OPEN")
                .openingCash(cleanOpening)
                .expectedCash(cleanOpening)
                .notes(notes != null && !notes.isBlank() ? notes.trim() : null)
                .openedAt(LocalDateTime.now())
                .build();
        shift = cashShiftRepository.save(shift);
        auditLogService.logForStore(storeId, "OPEN_SHIFT", "SHIFT", shift.getShiftId(),
                "Opened cash shift with ₹" + cleanOpening);
        return shift;
    }

    @Transactional
    public CashShiftEntity closeShift(String loginId, Double actualCash, String notes) {
        if (actualCash == null || actualCash < 0) {
            throw new BusinessException("Enter a valid non-negative actual cash count");
        }
        String storeId = StoreContext.getStoreId();
        CashShiftEntity shift = cashShiftRepository
                .findFirstByStoreIdAndCashierEmailIgnoreCaseAndStatusOrderByOpenedAtDesc(storeId, loginId, "OPEN")
                .orElseThrow(() -> new BusinessException("No open cash shift found to close"));

        ShiftTotals totals = computeTotalsSince(storeId, loginId, shift.getOpenedAt());
        double expected = roundTwo(shift.getOpeningCash() + totals.cashSales() - totals.cashRefunds());
        double actual = roundTwo(actualCash);
        double variance = roundTwo(actual - expected);

        shift.setCashSales(totals.cashSales());
        shift.setUpiSales(totals.upiSales());
        shift.setCashRefunds(totals.cashRefunds());
        shift.setOrderCount(totals.orderCount());
        shift.setExpectedCash(expected);
        shift.setActualCash(actual);
        shift.setVariance(variance);
        shift.setStatus("CLOSED");
        shift.setClosedAt(LocalDateTime.now());
        if (notes != null && !notes.isBlank()) {
            shift.setNotes(notes.trim());
        }
        shift.setAiWatchdogNote(buildAiWatchdogNote(shift, totals.refundCount()));

        shift = cashShiftRepository.save(shift);
        auditLogService.logForStore(storeId, "CLOSE_SHIFT", "SHIFT", shift.getShiftId(),
                "Closed shift expected=₹" + expected + " actual=₹" + actual + " variance=₹" + variance);
        return shift;
    }

    @Transactional(readOnly = true)
    public List<CashShiftEntity> listRecentShifts() {
        return cashShiftRepository.findTop30ByStoreIdOrderByOpenedAtDesc(StoreContext.getStoreId());
    }

    private ShiftTotals computeTotalsSince(String storeId, String loginId, LocalDateTime openedAt) {
        List<OrderEntity> orders = orderEntityRepository
                .findByStoreIdAndCreatedAtAfterOrderByCreatedAtDesc(storeId, openedAt.minusSeconds(1));
        double cashSales = 0.0;
        double upiSales = 0.0;
        double cashRefunds = 0.0;
        int orderCount = 0;
        int refundCount = 0;

        for (OrderEntity order : orders) {
            if (order.getCashierEmail() == null || !order.getCashierEmail().equalsIgnoreCase(loginId)) {
                continue;
            }
            PaymentDetails pd = order.getPaymentDetails();
            if (pd == null) continue;
            if (pd.getStatus() == PaymentDetails.PaymentStatus.COMPLETED) {
                orderCount++;
                cashSales += pd.getCashAmount() != null ? pd.getCashAmount() : 0.0;
                upiSales += pd.getUpiAmount() != null ? pd.getUpiAmount() : 0.0;
            } else if (pd.getStatus() == PaymentDetails.PaymentStatus.REFUNDED) {
                refundCount++;
                cashRefunds += pd.getCashAmount() != null ? pd.getCashAmount() : 0.0;
            }
        }
        return new ShiftTotals(roundTwo(cashSales), roundTwo(upiSales), roundTwo(cashRefunds), orderCount, refundCount);
    }

    private String buildAiWatchdogNote(CashShiftEntity shift, int refundCount) {
        double var = shift.getVariance() != null ? shift.getVariance() : 0.0;
        boolean notableIssue = Math.abs(var) >= 20.0 || refundCount >= 2;
        if (notableIssue && geminiService.isConfigured()) {
            try {
                String prompt = """
                        In 1 concise sentence (max 25 words), summarize this retail POS shift close for the store owner:
                        Cashier: %s, Opening: ₹%s, Cash Sales: ₹%s, Cash Refunds: ₹%s (%d refunds), Expected Cash: ₹%s, Actual Count: ₹%s, Variance: ₹%s.
                        """.formatted(
                        shift.getCashierName() != null ? shift.getCashierName() : shift.getCashierEmail(),
                        shift.getOpeningCash(), shift.getCashSales(), shift.getCashRefunds(), refundCount,
                        shift.getExpectedCash(), shift.getActualCash(), var);
                String aiNote = geminiService.generateText(prompt);
                if (aiNote != null && !aiNote.isBlank()) {
                    String trimmed = aiNote.trim().replaceAll("\\s+", " ");
                    return trimmed.length() > 480 ? trimmed.substring(0, 480) : trimmed;
                }
            } catch (RuntimeException ignored) {
                // Fall back to deterministic watchdog note below
            }
        }

        if (var <= -20.0) {
            return String.format("Cash shortage of ₹%.2f detected (%d refund(s) during shift). Verify cash drawer and refund receipts.",
                    Math.abs(var), refundCount);
        }
        if (var >= 20.0) {
            return String.format("Excess cash of ₹%.2f in drawer. Check for unrecorded cash sales or missed change.",
                    var);
        }
        if (refundCount >= 2) {
            return String.format("Drawer balanced (variance ₹%.2f), but %d refunds were processed during this shift.",
                    var, refundCount);
        }
        return "Drawer balanced within normal tolerance. No shrinkage anomalies detected.";
    }

    private double roundTwo(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private record ShiftTotals(double cashSales, double upiSales, double cashRefunds, int orderCount, int refundCount) {}
}
