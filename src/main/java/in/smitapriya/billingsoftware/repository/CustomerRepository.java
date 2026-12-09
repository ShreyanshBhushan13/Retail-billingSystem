package in.smitapriya.billingsoftware.repository;

import in.smitapriya.billingsoftware.entity.CustomerEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {
    Optional<CustomerEntity> findByPhoneNumber(String phoneNumber);
    List<CustomerEntity> findTop20ByOrderByTotalSpentDesc();
}
