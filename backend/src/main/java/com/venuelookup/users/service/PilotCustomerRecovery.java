package com.venuelookup.users.service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Only an independently verified operator can issue a digest in the private database.
 * Lock the account before consuming the code, matching the operator's lock order. */
@Service
@Profile("pilot")
public class PilotCustomerRecovery {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    public PilotCustomerRecovery(JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc; this.passwords = passwords;
    }

    @Transactional
    public void reset(String code, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new InvalidRegistrationException("newPassword", "Password must be at most 72 UTF-8 bytes");
        if (!code.matches("[a-f0-9]{64}")) throw new InvalidRecoveryException();
        String digest = PilotRegistrationInvites.digest(code);
        var candidates = jdbc.queryForList("""
            SELECT customer_id FROM pilot_customer_recovery
            WHERE token_digest=? AND expires_at > now()
            """, UUID.class, digest);
        if (candidates.isEmpty()) throw new InvalidRecoveryException();
        UUID id = candidates.getFirst();
        var versions = jdbc.queryForList("""
            SELECT credential_version FROM users WHERE id=? AND role='CUSTOMER'
            AND password_hash IS NOT NULL FOR UPDATE
            """, UUID.class, id);
        if (versions.isEmpty()) throw new InvalidRecoveryException();
        if (jdbc.update("""
            DELETE FROM pilot_customer_recovery WHERE customer_id=? AND token_digest=?
            AND credential_version=? AND expires_at > clock_timestamp()
            """, id, digest, versions.getFirst()) != 1) throw new InvalidRecoveryException();
        if (jdbc.update("""
            UPDATE users SET password_hash=?, credential_version=?, updated_at=now()
            WHERE id=? AND role='CUSTOMER' AND credential_version=?
            """, passwords.encode(password), UUID.randomUUID(), id, versions.getFirst()) != 1)
            throw new InvalidRecoveryException();
    }
}
