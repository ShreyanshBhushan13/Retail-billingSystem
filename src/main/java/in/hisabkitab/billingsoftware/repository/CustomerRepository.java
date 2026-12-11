package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.CustomerEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {
    Optional<CustomerEntity> findByPhoneNumber(String phoneNumber);
    Optional<CustomerEntity> findByStoreIdAndPhoneNumber(String storeId, String phoneNumber);
    List<CustomerEntity> findTop20ByOrderByTotalSpentDesc();
    List<CustomerEntity> findTop20ByStoreIdOrderByTotalSpentDesc(String storeId);
}
