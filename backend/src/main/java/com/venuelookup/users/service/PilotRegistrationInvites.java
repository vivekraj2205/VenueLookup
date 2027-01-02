package com.venuelookup.users.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.venuelookup.users.entity.UserRole;

/** Transactional, role- and email-bound invitation gate. No raw token is persisted or logged. */
@Component
public class PilotRegistrationInvites {
    private final JdbcTemplate jdbc;
    private final boolean pilot;

    public PilotRegistrationInvites(JdbcTemplate jdbc, Environment environment) {
        this.jdbc = jdbc;
        this.pilot = environment.acceptsProfiles(Profiles.of("pilot"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void consume(String code, String email, UserRole role) {
        if (!pilot) return;
        if (code == null || !code.matches("[a-f0-9]{64}")) throw new InvalidInvitationException();
        if (jdbc.update("""
                DELETE FROM pilot_registration_invites
                WHERE token_digest=? AND email=? AND role=? AND expires_at > now()
                """, digest(code), email, role.name()) != 1) throw new InvalidInvitationException();
    }

    static String digest(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
