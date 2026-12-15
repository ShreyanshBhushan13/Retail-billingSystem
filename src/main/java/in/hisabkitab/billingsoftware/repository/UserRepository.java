package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<UserEntity,Long> {
    Optional<UserEntity> findByEmail(String email);
    Optional<UserEntity> findByEmailIgnoreCase(String email);
    List<UserEntity> findAllByEmailIgnoreCase(String email);
    Optional<UserEntity> findByStoreIdAndEmailIgnoreCase(String storeId, String email);
    Optional<UserEntity> findByEmailIgnoreCaseAndStoreId(String email, String storeId);
    List<UserEntity> findAllByEmailIgnoreCase(String email);
    Optional<UserEntity> findByEmailIgnoreCaseAndStoreId(String email, String storeId);
    Optional<UserEntity> findByUserId(String userId);
    Optional<UserEntity> findByUserIdAndStoreId(String userId, String storeId);
    List<UserEntity> findAllByStoreId(String storeId);
    long countByRoleAndAccessApprovedTrue(String role);
    long countByStoreIdAndRoleAndAccessApprovedTrue(String storeId, String role);
}
