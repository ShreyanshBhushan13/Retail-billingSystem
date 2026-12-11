package in.hisabkitab.billingsoftware.Config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
public class ProductionConfigurationGuard implements ApplicationRunner {
    private final Environment environment;
    private final String jwtSecret;
    private final String databasePassword;

    public ProductionConfigurationGuard(Environment environment,
            @Value("${jwt.secret.key:}") String jwtSecret,
            @Value("${spring.datasource.password:}") String databasePassword) {
        this.environment = environment;
        this.jwtSecret = jwtSecret;
        this.databasePassword = databasePassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean localProfile = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(profile -> profile.equalsIgnoreCase("dev")
                        || profile.equalsIgnoreCase("local")
                        || profile.equalsIgnoreCase("mysql-dev"));
        if (localProfile) return;
        if (jwtSecret == null || jwtSecret.length() < 32 || jwtSecret.startsWith("dev-only-secret")) {
            throw new IllegalStateException("Set JWT_SECRET_KEY to a unique secret of at least 32 characters before starting outside a development profile.");
        }
        if (databasePassword == null || databasePassword.isBlank()) {
            throw new IllegalStateException("Set SPRING_DATASOURCE_PASSWORD before starting outside a development profile.");
        }
    }
}
