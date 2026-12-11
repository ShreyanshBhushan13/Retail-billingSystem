package in.hisabkitab.billingsoftware.service;

import in.hisabkitab.billingsoftware.Config.StoreContext;
import in.hisabkitab.billingsoftware.entity.AuditLogEntity;
import in.hisabkitab.billingsoftware.repository.AuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public void log(String action, String entityType, String entityId, String details) {
        logForStore(StoreContext.getStoreId(), action, entityType, entityId, details);
    }

    public void logForStore(String storeId, String action, String entityType, String entityId, String details) {
        logForStoreActor(storeId, action, entityType, entityId, details, currentActor());
    }

    public void logForStoreActor(String storeId, String action, String entityType, String entityId,
                                 String details, String actor) {
        AuditLogEntity entry = AuditLogEntity.builder()
                .storeId((storeId == null || storeId.isBlank()) ? StoreContext.DEFAULT_STORE_ID : storeId)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .actorEmail(actor == null || actor.isBlank() ? "SYSTEM" : actor)
                .details(details)
                .build();
        auditLogRepository.save(entry);
    }

    public List<AuditLogEntity> getRecentLogs() {
        return auditLogRepository.findTop100ByStoreIdOrderByCreatedAtDesc(StoreContext.getStoreId());
    }

    public List<AuditLogEntity> getRecentCashierLogins() {
        return auditLogRepository.findTop15ByStoreIdAndActionOrderByCreatedAtDesc(
                StoreContext.getStoreId(), "CASHIER_LOGIN");
    }

    public String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "SYSTEM";
    }
}
