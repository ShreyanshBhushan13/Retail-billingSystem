package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.PromoCodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCodeEntity, Long> {
    Optional<PromoCodeEntity> findByCodeIgnoreCase(String code);
    Optional<PromoCodeEntity> findByStoreIdAndCodeIgnoreCase(String storeId, String code);
    Optional<PromoCodeEntity> findByIdAndStoreId(Long id, String storeId);
    List<PromoCodeEntity> findAllByOrderByCreatedAtDesc();
    List<PromoCodeEntity> findAllByStoreIdOrderByCreatedAtDesc(String storeId);
    long countByStoreId(String storeId);
}
