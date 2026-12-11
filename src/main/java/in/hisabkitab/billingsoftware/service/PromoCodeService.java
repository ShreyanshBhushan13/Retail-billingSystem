package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.PromoCodeEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.exception.ResourceNotFoundException;
import in.hisabkitab.billingsoftware.io.PromoCodeRequest;
import in.hisabkitab.billingsoftware.io.PromoCodeResponse;
import in.hisabkitab.billingsoftware.repository.PromoCodeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PromoCodeService {

    private final PromoCodeRepository promoCodeRepository;
    private final AuditLogService auditLogService;

    public PromoCodeResponse createPromo(PromoCodeRequest request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new BusinessException("Promo code is required");
        }
        String storeId = StoreContext.getStoreId();
        String normalizedCode = request.getCode().trim().toUpperCase();
        if (promoCodeRepository.findByStoreIdAndCodeIgnoreCase(storeId, normalizedCode).isPresent()) {
            throw new BusinessException("Promo code already exists: " + normalizedCode);
        }
        if (request.getDiscountValue() == null || request.getDiscountValue() <= 0) {
            throw new BusinessException("Discount value must be positive");
        }
        PromoCodeEntity.DiscountType type = PromoCodeEntity.DiscountType.valueOf(
                request.getDiscountType() != null ? request.getDiscountType().toUpperCase() : "PERCENTAGE");
        if (type == PromoCodeEntity.DiscountType.PERCENTAGE && request.getDiscountValue() > 100) {
            throw new BusinessException("Percentage discount cannot exceed 100%");
        }

        PromoCodeEntity entity = PromoCodeEntity.builder()
                .storeId(storeId)
                .code(normalizedCode)
                .discountType(type)
                .discountValue(request.getDiscountValue())
                .minOrderAmount(request.getMinOrderAmount() != null ? request.getMinOrderAmount() : 0.0)
                .maxDiscountAmount(request.getMaxDiscountAmount())
                .expiryDate(request.getExpiryDate())
                .active(request.getActive() == null || request.getActive())
                .build();

        entity = promoCodeRepository.save(entity);
        auditLogService.log("CREATE_PROMO", "PROMO", entity.getCode(),
                "Created " + type + " promo value=" + entity.getDiscountValue());
        return toResponse(entity, null);
    }

    public List<PromoCodeResponse> listPromos() {
        return promoCodeRepository.findAllByStoreIdOrderByCreatedAtDesc(StoreContext.getStoreId())
                .stream()
                .map(p -> toResponse(p, null))
                .toList();
    }

    public void deletePromo(Long id) {
        PromoCodeEntity existing = promoCodeRepository.findByIdAndStoreId(id, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found"));
        promoCodeRepository.delete(existing);
        auditLogService.log("DELETE_PROMO", "PROMO", existing.getCode(), "Deleted promo code");
    }

    public PromoCodeResponse togglePromo(Long id) {
        PromoCodeEntity existing = promoCodeRepository.findByIdAndStoreId(id, StoreContext.getStoreId())
                .orElseThrow(() -> new ResourceNotFoundException("Promo code not found"));
        existing.setActive(!Boolean.TRUE.equals(existing.getActive()));
        existing = promoCodeRepository.save(existing);
        return toResponse(existing, null);
    }

    public PromoCodeResponse validateAndCalculate(String code, double subtotal) {
        PromoCodeEntity promo = validatePromoEntity(code, subtotal);
        double discount = calculateDiscount(promo, subtotal);
        return toResponse(promo, discount);
    }

    public PromoCodeEntity validatePromoEntity(String code, double subtotal) {
        PromoCodeEntity promo = promoCodeRepository.findByStoreIdAndCodeIgnoreCase(StoreContext.getStoreId(), code.trim())
                .orElseThrow(() -> new BusinessException("Invalid promo code: " + code));

        if (!Boolean.TRUE.equals(promo.getActive())) {
            throw new BusinessException("Promo code is inactive");
        }
        if (promo.getExpiryDate() != null && promo.getExpiryDate().isBefore(LocalDate.now())) {
            throw new BusinessException("Promo code has expired");
        }
        double minOrder = promo.getMinOrderAmount() != null ? promo.getMinOrderAmount() : 0.0;
        if (subtotal < minOrder) {
            throw new BusinessException("Minimum order amount of ₹" + String.format("%.2f", minOrder) + " required");
        }
        return promo;
    }

    public double calculateDiscount(PromoCodeEntity promo, double subtotal) {
        double discount;
        if (promo.getDiscountType() == PromoCodeEntity.DiscountType.PERCENTAGE) {
            discount = subtotal * (promo.getDiscountValue() / 100.0);
        } else {
            discount = promo.getDiscountValue();
        }
        if (promo.getMaxDiscountAmount() != null && promo.getMaxDiscountAmount() > 0) {
            discount = Math.min(discount, promo.getMaxDiscountAmount());
        }
        return Math.min(roundTwo(discount), subtotal);
    }

    public void incrementUsage(PromoCodeEntity promo) {
        promo.setUsageCount((promo.getUsageCount() != null ? promo.getUsageCount() : 0) + 1);
        promoCodeRepository.save(promo);
    }

    private double roundTwo(double val) {
        return Math.round(val * 100.0) / 100.0;
    }

    private PromoCodeResponse toResponse(PromoCodeEntity p, Double calculatedDiscount) {
        return PromoCodeResponse.builder()
                .id(p.getId())
                .code(p.getCode())
                .discountType(p.getDiscountType().name())
                .discountValue(p.getDiscountValue())
                .minOrderAmount(p.getMinOrderAmount())
                .maxDiscountAmount(p.getMaxDiscountAmount())
                .expiryDate(p.getExpiryDate())
                .active(p.getActive())
                .usageCount(p.getUsageCount())
                .calculatedDiscount(calculatedDiscount)
                .build();
    }
}
