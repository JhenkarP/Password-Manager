package com.PasswordManager.Backend;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTests {

    private static final String SECRET = "test-only-signing-key-0123456789abcdef";
    private static final String STRONG = "q7#Lm9vXz!2pRt8K";
    private static final String ANOTHER_STRONG = "Zt4!hN8$wQ1&cV6m";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private BCryptPasswordEncoder encoder;
    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry props) {
        props.add("VAULT_ENCRYPTION_KEY", () -> Base64.getEncoder().encodeToString(new byte[32]));
        props.add("JWT_SECRET", () -> SECRET);
        if (!Boolean.getBoolean("vault.test.postgres")) {
            props.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:authflow;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            props.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            props.add("spring.datasource.username", () -> "sa");
            props.add("spring.datasource.password", () -> "");
            props.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.H2Dialect");
        }
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private MvcResult send(String path, Object body, String address) throws Exception {
        return mvc.perform(post(path).with(from(address)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andReturn();
    }

    private String register(String name, String password, String address) throws Exception {
        MvcResult result = send("/api/user/register", java.util.Map.of("username", name, "password", password), address);
        assertEquals(201, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return name;
    }

    private MvcResult login(String name, String password, String address) throws Exception {
        return send("/api/user/login", java.util.Map.of("username", name, "password", password), address);
    }

    private String token(MvcResult login) throws Exception {
        JsonNode body = json.readTree(login.getResponse().getContentAsString());
        return body.get("token").asText();
    }

    private void makeAdmin(String name) {
        User admin = new User();
        admin.setUsername(name);
        admin.setPassword(encoder.encode(STRONG));
        admin.setRole("ROLE_ADMIN");
        users.save(admin);
    }

    @Test
    void refreshCookieIsHttpOnlySecureAndSameSiteStrict() throws Exception {
        String name = register(unique("cookie"), STRONG, "198.51.100.1");

        MvcResult result = login(name, STRONG, "198.51.100.1");

        assertEquals(200, result.getResponse().getStatus());
        String cookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(cookie);
        assertTrue(cookie.startsWith("refreshToken="));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Strict"));
        assertFalse(users.findByUsername(name).orElseThrow().getRefreshToken().contains("."),
                "the database must hold a hash, not the signed token");
    }

    @Test
    void accountLocksAfterRepeatedFailuresAndRevealsNothing() throws Exception {
        String name = register(unique("lock"), STRONG, "198.51.100.2");

        for (int i = 0; i < 5; i++) {
            assertEquals(401, login(name, "wrong-password-" + i, "198.51.100.2").getResponse().getStatus());
        }
        MvcResult correctButLocked = login(name, STRONG, "198.51.100.2");
        MvcResult unknownUser = login(unique("nobody"), "wrong-password", "198.51.100.2");

        assertEquals(401, correctButLocked.getResponse().getStatus());
        assertEquals(unknownUser.getResponse().getContentAsString(),
                correctButLocked.getResponse().getContentAsString());

        User locked = users.findByUsername(name).orElseThrow();
        locked.setLockedUntil(System.currentTimeMillis() - 1);
        users.save(locked);
        assertEquals(200, login(name, STRONG, "198.51.100.2").getResponse().getStatus());
    }

    @Test
    void tooManyAttemptsFromOneAddressGetsTooManyRequests() throws Exception {
        MvcResult last = null;
        for (int i = 0; i < 21; i++) {
            last = login(unique("spray"), "wrong-password", "198.51.100.3");
        }

        assertEquals(429, last.getResponse().getStatus());
        assertNotNull(last.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
        assertEquals(401, login(unique("other"), "wrong-password", "198.51.100.4").getResponse().getStatus());
    }

    @Test
    void invalidAndExpiredTokensAreUnauthorizedNotServerErrors() throws Exception {
        String expired = Jwts.builder().setSubject("someone")
                .setIssuedAt(new Date(System.currentTimeMillis() - 120_000))
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();

        for (String bearer : new String[] { expired, "not-a-token" }) {
            mvc.perform(get("/api/user/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(get("/api/user/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void malformedAndInvalidRequestsAreClientErrorsNotFalseUnauthorized() throws Exception {
        mvc.perform(post("/api/user/register").with(from("198.51.100.8"))
                .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());

        String name = register(unique("valid"), STRONG, "198.51.100.8");
        String bearer = "Bearer " + token(login(name, STRONG, "198.51.100.8"));
        mvc.perform(patch("/api/user/password").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("currentPassword", "", "newPassword", ""))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void weakPasswordsAreRejectedOnRegistration() throws Exception {
        MvcResult weak = send("/api/user/register",
                java.util.Map.of("username", unique("weak"), "password", "password1234"), "198.51.100.5");
        MvcResult shortOne = send("/api/user/register",
                java.util.Map.of("username", unique("short"), "password", "Ab1!"), "198.51.100.5");

        assertEquals(400, weak.getResponse().getStatus());
        assertEquals(400, shortOne.getResponse().getStatus());
    }

    @Test
    void changingPasswordRevokesTheRefreshCookieAndEnforcesThePolicy() throws Exception {
        String name = register(unique("change"), STRONG, "198.51.100.6");
        MvcResult session = login(name, STRONG, "198.51.100.6");
        String bearer = "Bearer " + token(session);
        String setCookie = session.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        Cookie refresh = new Cookie("refreshToken", setCookie.substring("refreshToken=".length(), setCookie.indexOf(';')));
        assertEquals(200, mvc.perform(post("/api/user/refresh").cookie(refresh)).andReturn().getResponse().getStatus());

        mvc.perform(patch("/api/user/password").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("currentPassword", STRONG, "newPassword", "weak"))))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/user/password").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(
                        java.util.Map.of("currentPassword", STRONG, "newPassword", ANOTHER_STRONG))))
                .andExpect(status().isOk());

        assertEquals(401, mvc.perform(post("/api/user/refresh").cookie(refresh)).andReturn().getResponse().getStatus());
        assertEquals(401, login(name, STRONG, "198.51.100.6").getResponse().getStatus());
        assertEquals(200, login(name, ANOTHER_STRONG, "198.51.100.6").getResponse().getStatus());
    }

    @Test
    void adminCanResetAUsersPasswordButNotAnAdministrators() throws Exception {
        String admin = unique("boss");
        makeAdmin(admin);
        String adminBearer = "Bearer " + token(login(admin, STRONG, "198.51.100.7"));
        String member = register(unique("member"), STRONG, "198.51.100.7");
        MvcResult memberSession = login(member, STRONG, "198.51.100.7");
        String cookie = memberSession.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        Cookie memberRefresh = new Cookie("refreshToken", cookie.substring("refreshToken=".length(), cookie.indexOf(';')));
        long memberId = users.findByUsername(member).orElseThrow().getId();
        long adminId = users.findByUsername(admin).orElseThrow().getId();

        mvc.perform(patch("/api/admin/users/" + memberId + "/password").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("newPassword", "weak"))))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/admin/users/" + memberId + "/password").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("newPassword", ANOTHER_STRONG))))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/admin/users/" + adminId + "/password").header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("newPassword", ANOTHER_STRONG))))
                .andExpect(status().isBadRequest());

        assertEquals(401, mvc.perform(post("/api/user/refresh").cookie(memberRefresh)).andReturn().getResponse().getStatus());
        assertEquals(401, login(member, STRONG, "198.51.100.7").getResponse().getStatus());
        assertEquals(200, login(member, ANOTHER_STRONG, "198.51.100.7").getResponse().getStatus());
    }
}
