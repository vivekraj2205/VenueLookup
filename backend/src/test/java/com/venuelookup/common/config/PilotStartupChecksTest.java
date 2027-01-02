package com.venuelookup.common.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class PilotStartupChecksTest {
    static final String URL = "jdbc:postgresql://db.example.com/venues?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory";
    @TempDir Path images;

    MockEnvironment valid() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("pilot");
        return env.withProperty("spring.datasource.url", URL)
                .withProperty("spring.datasource.username", "app")
                .withProperty("spring.datasource.password", "test-only")
                .withProperty("app.cors.allowed-origins", "https://preview.example.org,https://second.example.org")
                .withProperty("app.image-storage.provider", "local")
                .withProperty("app.image-storage.local-path", images.toString());
    }

    @Test void validPilotStarts() { assertDoesNotThrow(() -> PilotStartupChecks.validate(valid())); }
    @Test void devRemainsUnchanged() { assertDoesNotThrow(() -> PilotStartupChecks.validate(new MockEnvironment())); }
    @Test void seedersCannotRunInPilot() {
        var env = valid(); env.setActiveProfiles("pilot", "dev");
        assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(env));
    }
    @Test void rejectsWeakDatabaseTlsAndConflictingOptions() {
        for (String url : new String[] {URL.replace("verify-full", "require"),
                URL + "&sslmode=disable", URL + "&sslhostnameverifier=unsafe",
                URL.replace("db.example.com", "user:password@db.example.com"), "jdbc:postgresql://localhost/db"}) {
            assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(valid().withProperty("spring.datasource.url", url)));
        }
    }
    @Test void rejectsInsecureAndWildcardOrigins() {
        for (String origin : new String[] {"*", "http://preview.example.org", "https://*.example.org",
                "https://preview.example.org/path", "https://preview.example.org?token=x", "https://preview.example.org,"}) {
            assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(valid().withProperty("app.cors.allowed-origins", origin)));
        }
    }
    @Test void rejectsMissingStorageAndCredentials() {
        assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(valid().withProperty("app.image-storage.local-path", "relative")));
        assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(valid().withProperty("app.image-storage.provider", "s3")));
        assertThrows(IllegalStateException.class, () -> PilotStartupChecks.validate(valid().withProperty("spring.datasource.password", "")));
    }
}
