package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.PurchaseOrderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrderEntity, Long> {
    List<PurchaseOrderEntity> findAllByOrderByCreatedAtDesc();
    List<PurchaseOrderEntity> findAllByStoreIdOrderByCreatedAtDesc(String storeId);
    Optional<PurchaseOrderEntity> findByOrderNumber(String orderNumber);
    Optional<PurchaseOrderEntity> findByOrderNumberAndStoreId(String orderNumber, String storeId);
}
