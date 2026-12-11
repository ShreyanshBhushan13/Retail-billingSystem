package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {
    List<AuditLogEntity> findTop100ByOrderByCreatedAtDesc();
    List<AuditLogEntity> findTop100ByStoreIdOrderByCreatedAtDesc(String storeId);
    List<AuditLogEntity> findTop15ByStoreIdAndActionOrderByCreatedAtDesc(String storeId, String action);
}
