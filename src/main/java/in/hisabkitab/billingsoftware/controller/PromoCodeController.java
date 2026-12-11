package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.io.PromoCodeRequest;
import in.hisabkitab.billingsoftware.io.PromoCodeResponse;
import in.hisabkitab.billingsoftware.service.PromoCodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class PromoCodeController {
    private final PromoCodeService promoCodeService;

    @PostMapping("/admin/promos")
    @ResponseStatus(HttpStatus.CREATED)
    public PromoCodeResponse createPromo(@RequestBody PromoCodeRequest request) {
        return promoCodeService.createPromo(request);
    }

    @GetMapping("/admin/promos")
    public List<PromoCodeResponse> listPromos() {
        return promoCodeService.listPromos();
    }

    @PatchMapping("/admin/promos/{id}/toggle")
    public PromoCodeResponse togglePromo(@PathVariable Long id) {
        return promoCodeService.togglePromo(id);
    }

    @DeleteMapping("/admin/promos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePromo(@PathVariable Long id) {
        promoCodeService.deletePromo(id);
    }

    @GetMapping("/promos/validate")
    public PromoCodeResponse validatePromo(@RequestParam String code,
                                           @RequestParam(defaultValue = "0") double subtotal) {
        return promoCodeService.validateAndCalculate(code, subtotal);
    }
}
