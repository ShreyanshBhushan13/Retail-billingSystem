package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.ItemEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;

public interface ItemRepository extends JpaRepository<ItemEntity, Long> {
    Optional<ItemEntity> findByItemId(String id);

    Optional<ItemEntity> findByItemIdAndStoreId(String itemId, String storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ItemEntity i WHERE i.itemId = :itemId")
    Optional<ItemEntity> findByItemIdForUpdate(@Param("itemId") String itemId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ItemEntity i WHERE i.itemId = :itemId AND i.storeId = :storeId")
    Optional<ItemEntity> findByItemIdAndStoreIdForUpdate(@Param("itemId") String itemId, @Param("storeId") String storeId);

    Optional<ItemEntity> findBySkuIgnoreCase(String sku);

    Optional<ItemEntity> findByStoreIdAndSkuIgnoreCase(String storeId, String sku);

    @Query("SELECT i FROM ItemEntity i WHERE LOWER(i.sku) = LOWER(:sku) AND COALESCE(i.archived, false) = false")
    Optional<ItemEntity> findActiveBySku(@Param("sku") String sku);

    @Query("SELECT i FROM ItemEntity i WHERE i.storeId = :storeId AND LOWER(i.sku) = LOWER(:sku) AND COALESCE(i.archived, false) = false")
    Optional<ItemEntity> findActiveByStoreIdAndSku(@Param("storeId") String storeId, @Param("sku") String sku);

    @Query("SELECT i FROM ItemEntity i WHERE COALESCE(i.stockQuantity, 0) <= COALESCE(i.lowStockThreshold, 5) ORDER BY i.stockQuantity ASC")
    List<ItemEntity> findLowStockItems();

    Integer countByCategoryId(Long id);

    List<ItemEntity> findAllByCategoryId(Long id);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ItemEntity i WHERE i.category.id = :categoryId AND i.storeId = :storeId")
    int permanentlyDeleteByCategoryIdAndStoreId(@Param("categoryId") Long categoryId, @Param("storeId") String storeId);

    @Query("SELECT i FROM ItemEntity i WHERE COALESCE(i.archived, false) = false ORDER BY i.name")
    List<ItemEntity> findActiveItems();

    @Query("SELECT i FROM ItemEntity i WHERE i.storeId = :storeId AND COALESCE(i.archived, false) = false ORDER BY i.name")
    List<ItemEntity> findActiveItemsByStoreId(@Param("storeId") String storeId);

    @Query("SELECT i FROM ItemEntity i WHERE i.archived = true ORDER BY i.name")
    List<ItemEntity> findArchivedItems();

    @Query("SELECT i FROM ItemEntity i WHERE i.storeId = :storeId AND i.archived = true ORDER BY i.name")
    List<ItemEntity> findArchivedItemsByStoreId(@Param("storeId") String storeId);

    @Query("SELECT i FROM ItemEntity i WHERE i.category.id = :categoryId AND COALESCE(i.archived, false) = false")
    List<ItemEntity> findActiveByCategoryId(@Param("categoryId") Long categoryId);

    @Query("SELECT COUNT(i) FROM ItemEntity i WHERE i.category.id = :categoryId AND COALESCE(i.archived, false) = false")
    Integer countActiveByCategoryId(@Param("categoryId") Long categoryId);

    @Query("SELECT i FROM ItemEntity i WHERE i.itemId = :itemId AND i.archived = true")
    Optional<ItemEntity> findArchivedByItemId(@Param("itemId") String itemId);

    @Query("SELECT i FROM ItemEntity i WHERE i.storeId = :storeId AND i.itemId = :itemId AND i.archived = true")
    Optional<ItemEntity> findArchivedByItemIdAndStoreId(@Param("storeId") String storeId, @Param("itemId") String itemId);

    @Query("SELECT i FROM ItemEntity i WHERE COALESCE(i.archived, false) = false AND COALESCE(i.stockQuantity, 0) <= COALESCE(i.lowStockThreshold, 5) ORDER BY i.stockQuantity ASC")
    List<ItemEntity> findActiveLowStockItems();

    @Query("SELECT i FROM ItemEntity i WHERE i.storeId = :storeId AND COALESCE(i.archived, false) = false AND COALESCE(i.stockQuantity, 0) <= COALESCE(i.lowStockThreshold, 5) ORDER BY i.stockQuantity ASC")
    List<ItemEntity> findActiveLowStockItemsByStoreId(@Param("storeId") String storeId);
}
