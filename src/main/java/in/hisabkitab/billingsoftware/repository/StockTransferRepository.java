package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.StockTransferEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StockTransferRepository extends JpaRepository<StockTransferEntity, Long> {
    @Query("SELECT DISTINCT t FROM StockTransferEntity t LEFT JOIN FETCH t.lines WHERE t.sourceStoreId = :storeId OR t.destinationStoreId = :storeId ORDER BY t.createdAt DESC")
    List<StockTransferEntity> findAllForStore(@Param("storeId") String storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockTransferEntity> findByTransferNumber(String number);
}
