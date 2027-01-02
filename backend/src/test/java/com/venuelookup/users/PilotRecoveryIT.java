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
class PilotRecoveryIT {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
        .withDatabaseName("pilot_recovery").withUsername("test_runner").withPassword(UUID.randomUUID().toString());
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
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @Autowired tools.jackson.databind.ObjectMapper json;
    private final HttpClient client=HttpClient.newHttpClient();

    private String seed(UUID id, UUID version, String role, boolean expired, boolean wrongVersion) throws Exception {
        String email=id+"@example.test";
        jdbc.update("INSERT INTO users (id,email,display_name,password_hash,role,credential_version,created_at,updated_at) VALUES (?,?,?,?,?,?,now(),now())",
            id,email,"Recovery fixture",passwords.encode("original-password"),role,version);
        return code(id,wrongVersion?UUID.randomUUID():version,expired);
    }
    private String code(UUID id, UUID version, boolean expired) throws Exception {
        byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);
        String code=HexFormat.of().formatHex(bytes);
        String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        jdbc.update("""
            INSERT INTO pilot_customer_recovery (customer_id,credential_version,token_digest,issued_at,expires_at)
            VALUES (?,?,?,now()-interval '5 minutes',now() + (? * interval '1 second'))
            ON CONFLICT(customer_id) DO UPDATE SET credential_version=excluded.credential_version,
            token_digest=excluded.token_digest,issued_at=excluded.issued_at,expires_at=excluded.expires_at
            """,id,version,digest,expired?-60:600);
        return code;
    }
    private HttpRequest post(String path,String body) {
        return HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/"+path))
          .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }
    private HttpRequest reset(String code,String password) {
        return post("recover",json.writeValueAsString(java.util.Map.of("code",code,"newPassword",password)));
    }
    private HttpResponse<String> send(HttpRequest r) throws Exception {
        return client.send(r,HttpResponse.BodyHandlers.ofString());
    }
    private HttpResponse<String> login(UUID id,String password) throws Exception {
        return send(post("login",json.writeValueAsString(java.util.Map.of("email",id+"@example.test","password",password))));
    }
    private int me(String token) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/me"))
            .header("Authorization","Bearer "+token).GET().build()).statusCode();
    }
    @Test void recoveryIsScopedSingleUseAndRotatesCredentials() throws Exception {
        UUID id=UUID.randomUUID(),version=UUID.randomUUID();
        String token=seed(id,version,"CUSTOMER",false,false);
        String oldJwt=json.readTree(login(id,"original-password").body()).get("accessToken").asText();
        assertEquals(200,me(oldJwt));
        UUID ownerId=UUID.randomUUID(),profile=UUID.randomUUID(),venue=UUID.randomUUID(),reference=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,email,display_name,role) VALUES (?,?,?,'OWNER')",ownerId,ownerId+"@example.test","Test Owner");
        jdbc.update("INSERT INTO venue_owner_profiles(id,user_id,business_name) VALUES (?,?,?)",profile,ownerId,"Test Venue Co");
        jdbc.update("""
            INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,
            description,pricing_unit,price,capacity,indoor,status)
            VALUES (?,?,'Recovery fixture','Loft','100 Test Ave','Hyderabad','TG','Fixture','HOUR',100,80,true,'APPROVED')
            """,venue,profile);
        jdbc.update("INSERT INTO enquiry_drafts(customer_id,reference,venue_id,event_date,guest_count) VALUES (?,?,?,CURRENT_DATE+7,40)",
            id,reference,venue);
        assertEquals(400,send(reset(token,"é".repeat(40))).statusCode());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM pilot_customer_recovery WHERE customer_id=?",Integer.class,id));
        assertEquals(403,send(reset("0".repeat(64),"replacement-password")).statusCode());
        String expired=seed(UUID.randomUUID(),UUID.randomUUID(),"CUSTOMER",true,false);
        assertEquals(403,send(reset(expired,"replacement-password")).statusCode());
        String owner=seed(UUID.randomUUID(),UUID.randomUUID(),"OWNER",false,false);
        assertEquals(403,send(reset(owner,"replacement-password")).statusCode());
        String stale=seed(UUID.randomUUID(),UUID.randomUUID(),"CUSTOMER",false,true);
        assertEquals(403,send(reset(stale,"replacement-password")).statusCode());
        var a=client.sendAsync(reset(token,"replacement-password"),HttpResponse.BodyHandlers.ofString());
        var b=client.sendAsync(reset(token,"replacement-password"),HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(a,b).get();
        assertEquals(java.util.Set.of(204,403),java.util.Set.of(a.get().statusCode(),b.get().statusCode()));
        assertEquals(401,me(oldJwt));
        assertEquals(403,send(reset(token,"replacement-password")).statusCode());
        assertEquals(401,login(id,"original-password").statusCode());
        var logged=login(id,"replacement-password");
        assertEquals(200,logged.statusCode());
        assertEquals(200,me(json.readTree(logged.body()).get("accessToken").asText()));
        assertEquals(reference,jdbc.queryForObject("SELECT reference FROM enquiry_drafts WHERE customer_id=?",UUID.class,id));
        assertNotEquals(version,jdbc.queryForObject("SELECT credential_version FROM users WHERE id=?",UUID.class,id));
        retention.purge();
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM pilot_customer_recovery WHERE expires_at<=now()",Integer.class));
    }
}
