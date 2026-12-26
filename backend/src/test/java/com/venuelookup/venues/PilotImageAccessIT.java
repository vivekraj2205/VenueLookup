package com.venuelookup.venues;

import static org.junit.jupiter.api.Assertions.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
class PilotImageAccessIT {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
        .withDatabaseName("pilot_images").withUsername("test_runner").withPassword(UUID.randomUUID().toString());
    @TempDir static Path images;
    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username",POSTGRES::getUsername);
        r.add("spring.datasource.password",POSTGRES::getPassword);
        r.add("app.security.jwt.secret-base64",()->Base64.getEncoder().encodeToString(new byte[32]));
        r.add("app.image-storage.local-path",()->images.toString());
    }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwords;
    @Autowired tools.jackson.databind.ObjectMapper json;
    private final HttpClient http=HttpClient.newHttpClient();
    private UUID user(String role) {
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,email,display_name,role,password_hash) VALUES (?,?,?,?,?)",id,id+"@example.test","Synthetic",role,passwords.encode("synthetic-password"));
        return id;
    }
    private String login(UUID id) throws Exception {
        var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/auth/login"))
            .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(
                json.writeValueAsString(java.util.Map.of("email",id+"@example.test","password","synthetic-password")))).build();
        var r=http.send(req,HttpResponse.BodyHandlers.ofString());
        assertEquals(200,r.statusCode());
        return json.readTree(r.body()).get("accessToken").asText();
    }
    private HttpResponse<byte[]> get(String key,String token) throws Exception {
        var req=HttpRequest.newBuilder(URI.create("http://localhost:"+port+"/api/v1/images/"+key));
        if(token!=null) req.header("Authorization","Bearer "+token);
        return http.send(req.GET().build(),HttpResponse.BodyHandlers.ofByteArray());
    }
    @Test void imageVisibilityFollowsCurrentCatalogueAndOwner() throws Exception {
        UUID owner=user("OWNER"), other=user("OWNER"), admin=user("ADMIN"), customer=user("CUSTOMER");
        UUID profile=UUID.randomUUID(), venue=UUID.randomUUID(), image=UUID.randomUUID();
        jdbc.update("INSERT INTO venue_owner_profiles(id,user_id,business_name) VALUES (?,?,?)",profile,owner,"Synthetic");
        jdbc.update("""
            INSERT INTO venues(id,owner_profile_id,name,venue_type,street_address,city,state_code,
            description,pricing_unit,price,capacity,indoor,status)
            VALUES (?,?,'Image fixture','Loft','100 Test Ave','Hyderabad','TG','Fixture','HOUR',100,80,true,'PENDING')
            """,venue,profile);
        String key=UUID.randomUUID()+".png", orphan=UUID.randomUUID()+".png";
        byte[] bytes={1,2,3,4};
        Files.write(images.resolve(key),bytes);
        Files.write(images.resolve(orphan),bytes);
        jdbc.update("INSERT INTO venue_images(id,venue_id,image_url,alt_text,storage_key) VALUES (?,?,?,?,?)",
            image,venue,"/api/v1/images/"+key,"Fixture",key);
        String ownerToken=login(owner), otherToken=login(other), adminToken=login(admin), customerToken=login(customer);
        assertEquals(404,get(key,null).statusCode());
        assertEquals(404,get(key,otherToken).statusCode());
        assertEquals(404,get(key,customerToken).statusCode());
        assertArrayEquals(bytes,get(key,ownerToken).body());
        assertArrayEquals(bytes,get(key,adminToken).body());
        jdbc.update("UPDATE venues SET status='APPROVED' WHERE id=?",venue);
        var publicImage=get(key,null);
        assertEquals(200,publicImage.statusCode());
        assertArrayEquals(bytes,publicImage.body());
        assertTrue(publicImage.headers().firstValue("Cache-Control").orElse("").contains("no-store"));
        jdbc.update("UPDATE venues SET status='PENDING' WHERE id=?",venue);
        assertEquals(404,get(key,null).statusCode());
        assertEquals(404,get(orphan,adminToken).statusCode());
        jdbc.update("DELETE FROM venue_images WHERE id=?",image);
        assertEquals(404,get(key,ownerToken).statusCode()); // bytes remain on disk
        assertEquals(404,get(key,adminToken).statusCode());
    }
    @Test void realHttpRejectsOversizedAndChunkedRequests() throws Exception {
        URI url=URI.create("http://localhost:"+port+"/api/v1/auth/login");
        var oversized=HttpRequest.newBuilder(url).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString("x".repeat(65537))).build();
        assertEquals(413,http.send(oversized,HttpResponse.BodyHandlers.ofString()).statusCode());
        var chunked=HttpRequest.newBuilder(url).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofInputStream(()->new java.io.ByteArrayInputStream("{}".getBytes()))).build();
        assertEquals(411,http.send(chunked,HttpResponse.BodyHandlers.ofString()).statusCode());
    }
}
