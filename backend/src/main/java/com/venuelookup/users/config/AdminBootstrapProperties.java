package com.venuelookup.users.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security.bootstrap-admin")
public record AdminBootstrapProperties(String email, String password, String displayName) {
}
