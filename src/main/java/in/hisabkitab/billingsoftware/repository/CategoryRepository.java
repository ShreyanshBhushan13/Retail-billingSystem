package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.CategoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<CategoryEntity,Long> {
    Optional<CategoryEntity> findByCategoryId(String categoryId);

    Optional<CategoryEntity> findByCategoryIdAndStoreId(String categoryId, String storeId);

    @Query("SELECT c FROM CategoryEntity c WHERE COALESCE(c.archived, false) = false ORDER BY c.name")
    List<CategoryEntity> findActiveCategories();

    @Query("SELECT c FROM CategoryEntity c WHERE c.storeId = :storeId AND COALESCE(c.archived, false) = false ORDER BY c.name")
    List<CategoryEntity> findActiveCategoriesByStoreId(@Param("storeId") String storeId);

    @Query("SELECT c FROM CategoryEntity c WHERE c.archived = true ORDER BY c.name")
    List<CategoryEntity> findArchivedCategories();

    @Query("SELECT c FROM CategoryEntity c WHERE c.storeId = :storeId AND c.archived = true ORDER BY c.name")
    List<CategoryEntity> findArchivedCategoriesByStoreId(@Param("storeId") String storeId);
}
