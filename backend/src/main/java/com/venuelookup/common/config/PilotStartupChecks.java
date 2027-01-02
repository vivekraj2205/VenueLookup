package com.venuelookup.common.config;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Fail before initialization of the database or seeders in a hosted pilot. */
public final class PilotStartupChecks {
    private PilotStartupChecks() {}

    public static void validate(Environment env) {
        if (!env.acceptsProfiles(Profiles.of("pilot"))) return;
        require(!env.acceptsProfiles(Profiles.of("dev")), "The pilot and dev profiles cannot be combined");
        require(secureDatabase(env.getProperty("spring.datasource.url")), "Pilot requires a verified TLS PostgreSQL JDBC URL");
        require(nonBlank(env.getProperty("spring.datasource.username")) &&
                nonBlank(env.getProperty("spring.datasource.password")), "Pilot requires explicit database credentials");
        String origins = env.getProperty("app.cors.allowed-origins", "");
        require(Arrays.stream(origins.split(",", -1)).allMatch(PilotStartupChecks::secureOrigin),
                "Pilot requires exact HTTPS frontend origins");
        // No metered object store in the initial VM pilot. An existing path must be a durable mounted volume.
        require("local".equals(env.getProperty("app.image-storage.provider")), "Pilot requires local durable image storage");
        String storage = env.getProperty("app.image-storage.local-path", "");
        Path root;
        try { root = Path.of(storage); }
        catch (RuntimeException ex) { throw new IllegalStateException("Pilot needs a durable writable image directory"); }
        require(root.isAbsolute() && !root.normalize().equals(Path.of("/")) &&
                Files.isDirectory(root) && Files.isWritable(root), "Pilot needs a durable writable image directory");
    }

    static boolean secureOrigin(String value) {
        try {
            URI uri = URI.create(value.trim());
            return "https".equals(uri.getScheme()) && uri.getHost() != null &&
                    uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null &&
                    uri.getPath().isEmpty() && uri.getPort() != 0 && uri.getPort() <= 65535;
        } catch (RuntimeException ex) { return false; }
    }

    static boolean secureDatabase(String value) {
        if (value == null || !value.startsWith("jdbc:postgresql://")) return false;
        try {
            URI uri = URI.create(value.substring(5));
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null ||
                    uri.getPath().length() < 2 || uri.getRawQuery() == null) return false;
            Map<String, String> options = new HashMap<>();
            for (String pair : uri.getRawQuery().split("&", -1)) {
                String[] kv = pair.split("=", 2);
                if (kv.length != 2 || options.putIfAbsent(kv[0], kv[1]) != null) return false;
            }
            return "verify-full".equals(options.get("sslmode")) &&
                    "org.postgresql.ssl.DefaultJavaSSLFactory".equals(options.get("sslfactory")) &&
                    options.size() == 2;
        } catch (RuntimeException ex) { return false; }
    }

    private static boolean nonBlank(String value) { return value != null && !value.isBlank(); }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
