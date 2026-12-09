package in.smitapriya.billingsoftware.repository;

import in.smitapriya.billingsoftware.entity.PromoCodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromoCodeRepository extends JpaRepository<PromoCodeEntity, Long> {
    Optional<PromoCodeEntity> findByCodeIgnoreCase(String code);
    List<PromoCodeEntity> findAllByOrderByCreatedAtDesc();
}
