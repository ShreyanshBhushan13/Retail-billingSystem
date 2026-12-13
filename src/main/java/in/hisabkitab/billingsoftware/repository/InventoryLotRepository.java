package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.InventoryLotEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.time.LocalDate;

public interface InventoryLotRepository extends JpaRepository<InventoryLotEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT lot FROM InventoryLotEntity lot WHERE lot.storeId = :storeId AND lot.itemId = :itemId AND lot.quantity > 0 AND (lot.expiryDate IS NULL OR lot.expiryDate >= :today) ORDER BY CASE WHEN lot.expiryDate IS NULL THEN 1 ELSE 0 END, lot.expiryDate ASC, lot.id ASC")
    List<InventoryLotEntity> findAvailableForUpdate(@Param("storeId") String storeId, @Param("itemId") String itemId, @Param("today") LocalDate today);

    List<InventoryLotEntity> findByStoreIdAndItemIdOrderByExpiryDateAsc(String storeId, String itemId);

    boolean existsByStoreIdAndItemId(String storeId, String itemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT lot FROM InventoryLotEntity lot WHERE lot.storeId = :storeId AND lot.itemId = :itemId AND lot.quantity > 0 ORDER BY CASE WHEN lot.expiryDate IS NULL THEN 1 ELSE 0 END, lot.expiryDate ASC, lot.id ASC")
    List<InventoryLotEntity> findAllAvailableForUpdate(@Param("storeId") String storeId, @Param("itemId") String itemId);
}
