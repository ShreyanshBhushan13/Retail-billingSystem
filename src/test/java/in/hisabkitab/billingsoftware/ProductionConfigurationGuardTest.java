package in.hisabkitab.billingsoftware;

import in.hisabkitab.billingsoftware.Config.ProductionConfigurationGuard;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class ProductionConfigurationGuardTest {
    @Test
    void rejectsDevelopmentJwtSecretOutsideDevelopmentProfiles() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        ProductionConfigurationGuard guard = new ProductionConfigurationGuard(environment,
                "dev-only-secret-key-please-set-32-char-env-var!", "db-secret");
        assertThrows(IllegalStateException.class, () -> guard.run(new DefaultApplicationArguments()));
    }

    @Test
    void acceptsProductionSecretsWhenConfigured() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");
        ProductionConfigurationGuard guard = new ProductionConfigurationGuard(environment,
                "unique-production-jwt-signing-secret-over-32-chars", "db-secret");
        assertDoesNotThrow(() -> guard.run(new DefaultApplicationArguments()));
    }
}
