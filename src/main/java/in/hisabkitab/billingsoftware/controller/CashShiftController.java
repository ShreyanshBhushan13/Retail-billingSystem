package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.CashShiftEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.service.CashShiftService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/shifts")
@RequiredArgsConstructor
public class CashShiftController {

    private final CashShiftService cashShiftService;

    @GetMapping("/current")
    public ResponseEntity<CashShiftEntity> getCurrentShift(@AuthenticationPrincipal UserDetails principal) {
        if (principal == null) {
            throw new BusinessException("Authentication required");
        }
        CashShiftEntity current = cashShiftService.getCurrentShift(principal.getUsername());
        return current != null ? ResponseEntity.ok(current) : ResponseEntity.noContent().build();
    }

    @PostMapping("/open")
    public CashShiftEntity openShift(@AuthenticationPrincipal UserDetails principal,
                                     @RequestBody(required = false) Map<String, Object> body) {
        if (principal == null) {
            throw new BusinessException("Authentication required");
        }
        Double openingCash = body != null && body.get("openingCash") != null
                ? Double.valueOf(String.valueOf(body.get("openingCash"))) : 0.0;
        String notes = body != null && body.get("notes") != null ? String.valueOf(body.get("notes")) : null;
        return cashShiftService.openShift(principal.getUsername(), openingCash, notes);
    }

    @PostMapping("/close")
    public CashShiftEntity closeShift(@AuthenticationPrincipal UserDetails principal,
                                      @RequestBody Map<String, Object> body) {
        if (principal == null || body == null || body.get("actualCash") == null) {
            throw new BusinessException("Actual closing cash count is required");
        }
        Double actualCash = Double.valueOf(String.valueOf(body.get("actualCash")));
        String notes = body.get("notes") != null ? String.valueOf(body.get("notes")) : null;
        return cashShiftService.closeShift(principal.getUsername(), actualCash, notes);
    }

    @GetMapping
    public List<CashShiftEntity> listShifts() {
        return cashShiftService.listRecentShifts();
    }
}
