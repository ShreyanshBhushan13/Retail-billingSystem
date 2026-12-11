package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.StockMovementEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockMovementRepository extends JpaRepository<StockMovementEntity, Long> {
    List<StockMovementEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<StockMovementEntity> findByStoreIdOrderByCreatedAtDesc(String storeId, Pageable pageable);
    List<StockMovementEntity> findByItemIdOrderByCreatedAtDesc(String itemId, Pageable pageable);
    List<StockMovementEntity> findByStoreIdAndItemIdOrderByCreatedAtDesc(String storeId, String itemId, Pageable pageable);
}
