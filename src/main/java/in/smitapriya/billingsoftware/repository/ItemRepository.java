package in.smitapriya.billingsoftware.repository;

import in.smitapriya.billingsoftware.entity.ItemEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ItemRepository extends JpaRepository<ItemEntity, Long> {
    Optional<ItemEntity> findByItemId(String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ItemEntity i WHERE i.itemId = :itemId")
    Optional<ItemEntity> findByItemIdForUpdate(@Param("itemId") String itemId);

    Optional<ItemEntity> findBySkuIgnoreCase(String sku);

    @Query("SELECT i FROM ItemEntity i WHERE COALESCE(i.stockQuantity, 0) <= COALESCE(i.lowStockThreshold, 5) ORDER BY i.stockQuantity ASC")
    List<ItemEntity> findLowStockItems();

    Integer countByCategoryId(Long id);
}
