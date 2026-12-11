package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.StoreSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoreSettingsRepository extends JpaRepository<StoreSettingsEntity, Long> {
    Optional<StoreSettingsEntity> findByStoreId(String storeId);
    Optional<StoreSettingsEntity> findByStoreCodeIgnoreCase(String storeCode);
    boolean existsByStoreCodeIgnoreCase(String storeCode);
}
