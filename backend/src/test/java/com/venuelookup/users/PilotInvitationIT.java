package com.venuelookup.users;

import static org.junit.jupiter.api.Assertions.*;
import java.net.URI;
import java.net.http.*;
import java.time.Instant;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("pilot")
class PilotInvitationIT {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
        .withDatabaseName("pilot_invites").withUsername("test_runner").withPassword(UUID.randomUUID().toString());
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("app.security.jwt.secret-base64", () -> Base64.getEncoder().encodeToString(new byte[32]));
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.venuelookup.enquiries.service.EnquiryRetentionService retention;
    private final HttpClient client=HttpClient.newHttpClient();
    private String invite(String email,String role,boolean expired) throws Exception {
        byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);
        String code=HexFormat.of().formatHex(bytes);
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        jdbc.update("INSERT INTO pilot_registration_invites VALUES (?,?,?,?)",digest,email,role,
            java.sql.Timestamp.from(Instant.now().plusSeconds(expired?-60:3600)));
        return code;
    }
    private HttpRequest request(String email,String role,String code) {
        return HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/register"))
          .header("Content-Type","application/json").header("X-Forwarded-For",UUID.randomUUID().toString())
          .POST(HttpRequest.BodyPublishers.ofString("""
            {"email":"%s","role":"%s","displayName":"Pilot Test","businessName":"Test Venue",
             "password":"test-password-long","invitationCode":"%s"}
            """.formatted(email,role,code))).build();
    }
    private int register(String email,String role,String code) throws Exception {
        return client.send(request(email,role,code),HttpResponse.BodyHandlers.ofString()).statusCode();
    }
    @Test void onlyMatchingUnexpiredInviteCanCreateAnAccountOnce() throws Exception {
        String email="customer-"+UUID.randomUUID()+"@example.test", other="other-"+UUID.randomUUID()+"@example.test";
        String code=invite(email,"CUSTOMER",false);
        assertEquals(403,register(email,"CUSTOMER",""));
        assertEquals(403,register(other,"CUSTOMER",code));
        assertEquals(403,register(email,"OWNER",code));
        assertEquals(403,register(email,"CUSTOMER",invite(email,"CUSTOMER",true)));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM users WHERE email IN (?,?)",Integer.class,email,other));
        var a=client.sendAsync(request(email,"CUSTOMER",code),HttpResponse.BodyHandlers.ofString());
        var b=client.sendAsync(request(email,"CUSTOMER",code),HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(a,b).get();
        assertEquals(java.util.Set.of(201,403),java.util.Set.of(a.get().statusCode(),b.get().statusCode()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM users WHERE email=?",Integer.class,email));
        assertEquals(403,register(email,"CUSTOMER",code));
        String owner="owner-"+UUID.randomUUID()+"@example.test";
        assertEquals(201,register(owner,"OWNER",invite(owner,"OWNER",false)));
        // A duplicate account is a failed transaction; its valid invite must remain unused.
        String duplicate=invite(email,"CUSTOMER",false);
        long before=jdbc.queryForObject("SELECT count(*) FROM pilot_registration_invites WHERE email=?",Long.class,email);
        assertEquals(409,register(email,"CUSTOMER",duplicate));
        assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM pilot_registration_invites WHERE email=?",Long.class,email));
        retention.purge();
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM pilot_registration_invites WHERE expires_at <= now()",Integer.class));
        assertEquals(before-1,jdbc.queryForObject("SELECT count(*) FROM pilot_registration_invites WHERE email=?",Long.class,email));
        // Vary spoofed forwarding headers; the actual transport peer is unchanged.
        boolean rateLimited=false;
        for(int attempt=0;attempt<25;attempt++){
            var response=client.send(request(other,"CUSTOMER","invalid"),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()==429){
                assertTrue(response.headers().firstValue("Retry-After").isPresent());
                rateLimited=true;break;
            }
            assertEquals(403,response.statusCode());
        }
        assertTrue(rateLimited);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM users WHERE email=?",Integer.class,other));
    }
}
