package in.smitapriya.billingsoftware.service;

import in.smitapriya.billingsoftware.entity.AuditLogEntity;
import in.smitapriya.billingsoftware.repository.AuditLogRepository;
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
        String actor = currentActor();
        AuditLogEntity entry = AuditLogEntity.builder()
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .actorEmail(actor)
                .details(details)
                .build();
        auditLogRepository.save(entry);
    }

    public List<AuditLogEntity> getRecentLogs() {
        return auditLogRepository.findTop100ByOrderByCreatedAtDesc();
    }

    public String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getName())) {
            return auth.getName();
        }
        return "SYSTEM";
    }
}
