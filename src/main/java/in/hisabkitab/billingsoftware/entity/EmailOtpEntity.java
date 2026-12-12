package in.hisabkitab.billingsoftware.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "auth_email_otps", uniqueConstraints = @UniqueConstraint(
        name = "uk_auth_email_otp_email_purpose", columnNames = {"email", "purpose"}))
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailOtpEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 190)
    private String email;

    @Column(nullable = false, length = 24)
    private String purpose;

    @Column(name = "code_hash", nullable = false, length = 100)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;
}
