package com.venuelookup.users.service;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.venuelookup.users.dto.AccountDeletionRequest;

@Service
public class CustomerDeletionService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final LoginThrottle throttle;

    public CustomerDeletionService(JdbcTemplate jdbc, PasswordEncoder passwords, LoginThrottle throttle) {
        this.jdbc=jdbc; this.passwords=passwords; this.throttle=throttle;
    }

    @Transactional
    public void delete(UUID actor, AccountDeletionRequest request, String remoteAddress) {
        if (!Boolean.TRUE.equals(request.confirmPermanentDeletion())) throw new InvalidCredentialsException();
        var row=jdbc.query("""
                SELECT email,password_hash FROM users WHERE id=? AND role='CUSTOMER' FOR UPDATE
                """, (rs,n)->new Credentials(rs.getString("email"),rs.getString("password_hash")),actor)
                .stream().findFirst().orElseThrow(InvalidCredentialsException::new);
        throttle.checkAllowed(row.email(),remoteAddress);
        if (row.hash()==null || !passwords.matches(request.password(),row.hash())) {
            throttle.recordFailure(row.email(),remoteAddress);
            throw new InvalidCredentialsException();
        }
        // Cascades erase private drafts, reviews, tombstones and owner grants atomically.
        // Legacy booking/audit FK RESTRICT protects pre-existing records: return 409,
        // never partially erase an account or silently delete reservation history.
        if (jdbc.update("DELETE FROM users WHERE id=? AND role='CUSTOMER'",actor)!=1)
            throw new InvalidCredentialsException();
        throttle.recordSuccess(row.email(),remoteAddress);
    }

    private record Credentials(String email,String hash) {}
}
