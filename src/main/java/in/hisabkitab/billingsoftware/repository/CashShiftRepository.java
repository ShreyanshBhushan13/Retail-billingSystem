package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.CashShiftEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CashShiftRepository extends JpaRepository<CashShiftEntity, Long> {
    Optional<CashShiftEntity> findFirstByStoreIdAndCashierEmailIgnoreCaseAndStatusOrderByOpenedAtDesc(
            String storeId, String cashierEmail, String status);

    List<CashShiftEntity> findTop30ByStoreIdOrderByOpenedAtDesc(String storeId);
}
