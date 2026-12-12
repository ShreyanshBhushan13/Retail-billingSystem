package in.hisabkitab.billingsoftware.repository;

import in.hisabkitab.billingsoftware.entity.EmailOtpEntity;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EmailOtpRepository extends JpaRepository<EmailOtpEntity, Long> {
    Optional<EmailOtpEntity> findByEmailAndPurpose(String email, String purpose);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from EmailOtpEntity otp where otp.email = :email and otp.purpose = :purpose")
    int deleteByEmailAndPurpose(@Param("email") String email, @Param("purpose") String purpose);
}
