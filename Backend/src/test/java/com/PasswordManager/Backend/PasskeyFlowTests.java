package com.PasswordManager.Backend;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.PasskeyCredentialRepository;
import com.PasswordManager.Backend.repository.RecoveryCodeRepository;
import com.PasswordManager.Backend.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest
@AutoConfigureMockMvc
class PasskeyFlowTests {

    private static final String ORIGIN = "https://localhost";
    private static final String STRONG = "q7#Lm9vXz!2pRt8K";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository users;
    @Autowired
    private PasskeyCredentialRepository passkeys;
    @Autowired
    private RecoveryCodeRepository recoveryCodes;
    @Autowired
    private BCryptPasswordEncoder encoder;
    @Autowired
    private ObjectMapper json;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry props) {
        props.add("VAULT_ENCRYPTION_KEY", () -> java.util.Base64.getEncoder().encodeToString(new byte[32]));
        props.add("JWT_SECRET", () -> "test-only-signing-key-0123456789abcdef");
        props.add("WEBAUTHN_RP_ID", () -> "localhost");
        props.add("WEBAUTHN_ORIGINS", () -> ORIGIN);
        if (!Boolean.getBoolean("vault.test.postgres")) {
            props.add("spring.datasource.url",
                    () -> "jdbc:h2:mem:passkeys;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            props.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
            props.add("spring.datasource.username", () -> "sa");
            props.add("spring.datasource.password", () -> "");
            props.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.H2Dialect");
        }
    }

    // ----- helpers -----

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private MvcResult call(MockHttpServletRequestBuilder request, Object body, String bearer, String address)
            throws Exception {
        request.with(r -> {
            r.setRemoteAddr(address);
            return r;
        }).contentType(MediaType.APPLICATION_JSON);
        if (body != null) {
            request.content(json.writeValueAsString(body));
        }
        if (bearer != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        }
        return mvc.perform(request).andReturn();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }

    private String register(String address) throws Exception {
        String name = unique("pk");
        MvcResult result = call(post("/api/user/register"), Map.of("username", name, "password", STRONG), null, address);
        assertEquals(201, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return name;
    }

    private MvcResult passwordLogin(String name, String address) throws Exception {
        return call(post("/api/user/login"), Map.of("username", name, "password", STRONG), null, address);
    }

    private String bearer(String name, String address) throws Exception {
        return body(passwordLogin(name, address)).get("token").asText();
    }

    /** Registers the authenticator for the user and returns the recovery codes issued with the first passkey. */
    private List<String> enroll(String name, SoftwareAuthenticator device, String address) throws Exception {
        String bearer = bearer(name, address);
        MvcResult options = call(post("/api/passkeys/register/options"), Map.of("currentPassword", STRONG), bearer, address);
        assertEquals(200, options.getResponse().getStatus(), options.getResponse().getContentAsString());
        JsonNode started = body(options);

        MvcResult finished = call(post("/api/passkeys/register/verify"),
                Map.of("ceremonyId", started.get("ceremonyId").asText(),
                        "credential", device.register(started.get("options")),
                        "nickname", "Test device"),
                bearer, address);
        assertEquals(201, finished.getResponse().getStatus(), finished.getResponse().getContentAsString());

        List<String> codes = new ArrayList<>();
        body(finished).get("recoveryCodes").forEach(code -> codes.add(code.asText()));
        return codes;
    }

    private String startSecondFactor(String name, String address) throws Exception {
        MvcResult login = passwordLogin(name, address);
        assertEquals(200, login.getResponse().getStatus());
        JsonNode result = body(login);
        assertTrue(result.get("mfaRequired").asBoolean());
        assertFalse(result.has("token"), "no session before the second factor");
        assertNull(login.getResponse().getHeader(HttpHeaders.SET_COOKIE), "no cookie before the second factor");
        return result.get("mfaToken").asText();
    }

    private MvcResult passkeyLogin(String mfaToken, SoftwareAuthenticator device, String address) throws Exception {
        MvcResult options = call(post("/api/user/login/passkey/options"), Map.of("mfaToken", mfaToken), null, address);
        assertEquals(200, options.getResponse().getStatus(), options.getResponse().getContentAsString());
        return call(post("/api/user/login/passkey/verify"),
                Map.of("mfaToken", mfaToken, "credential", device.assertion(body(options))), null, address);
    }

    // ----- tests -----

    @Test
    void passkeyBecomesRequiredAndSignsInOnce() throws Exception {
        String address = "203.0.113.11";
        String name = register(address);
        SoftwareAuthenticator device = new SoftwareAuthenticator("localhost", ORIGIN);

        String bearer = bearer(name, address);
        MvcResult wrongPassword = call(post("/api/passkeys/register/options"),
                Map.of("currentPassword", "not-my-password"), bearer, address);
        assertEquals(403, wrongPassword.getResponse().getStatus());

        List<String> codes = enroll(name, device, address);
        assertEquals(10, codes.size());
        assertTrue(codes.get(0).matches("[A-Z2-9]{4}(-[A-Z2-9]{4}){3}"), "readable recovery code format");

        JsonNode listed = body(call(get("/api/passkeys"), null, sessionToken(name, device, address), address));
        assertEquals(1, listed.get("passkeys").size());
        assertEquals(10, listed.get("recoveryCodesRemaining").asInt());

        String mfaToken = startSecondFactor(name, address);
        MvcResult optionsResult = call(post("/api/user/login/passkey/options"), Map.of("mfaToken", mfaToken), null, address);
        JsonNode options = body(optionsResult);
        assertEquals(device.credentialId(),
                options.get("publicKey").get("allowCredentials").get(0).get("id").asText());

        Object assertion = device.assertion(options);
        MvcResult verified = call(post("/api/user/login/passkey/verify"),
                Map.of("mfaToken", mfaToken, "credential", assertion), null, address);
        assertEquals(200, verified.getResponse().getStatus(), verified.getResponse().getContentAsString());
        assertTrue(body(verified).has("token"));
        assertTrue(verified.getResponse().getHeader(HttpHeaders.SET_COOKIE).contains("SameSite=Strict"));
        assertTrue(passkeys.findByUserOrderByCreatedAtAsc(users.findByUsername(name).orElseThrow()).get(0)
                .getSignatureCount() > 0);

        MvcResult replay = call(post("/api/user/login/passkey/verify"),
                Map.of("mfaToken", mfaToken, "credential", assertion), null, address);
        assertEquals(401, replay.getResponse().getStatus(), "a signed answer cannot be replayed");
    }

    /** Signs in with the second factor (the password alone no longer opens a session) and returns the token. */
    private String sessionToken(String name, SoftwareAuthenticator device, String address) throws Exception {
        MvcResult result = passkeyLogin(startSecondFactor(name, address), device, address);
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return body(result).get("token").asText();
    }

    @Test
    void forgedAnswersAreRejectedAndEventuallyLockTheAccount() throws Exception {
        String address = "203.0.113.12";
        String name = register(address);
        SoftwareAuthenticator device = new SoftwareAuthenticator("localhost", ORIGIN);
        enroll(name, device, address);
        SoftwareAuthenticator forgery = device.forgery();

        for (int i = 0; i < 5; i++) {
            MvcResult result = passkeyLogin(startSecondFactor(name, address), forgery, address);
            assertEquals(401, result.getResponse().getStatus());
        }

        MvcResult locked = passwordLogin(name, address);
        assertEquals(401, locked.getResponse().getStatus());
        assertEquals("Invalid username or password", locked.getResponse().getContentAsString());
    }

    @Test
    void recoveryCodesWorkOnceAndAreCaseAndDashInsensitive() throws Exception {
        String address = "203.0.113.13";
        String name = register(address);
        List<String> codes = enroll(name, new SoftwareAuthenticator("localhost", ORIGIN), address);
        String spoken = codes.get(0).replace("-", "").toLowerCase();

        MvcResult first = call(post("/api/user/login/recovery"),
                Map.of("mfaToken", startSecondFactor(name, address), "code", spoken), null, address);
        assertEquals(200, first.getResponse().getStatus(), first.getResponse().getContentAsString());
        assertTrue(body(first).has("token"));

        MvcResult reused = call(post("/api/user/login/recovery"),
                Map.of("mfaToken", startSecondFactor(name, address), "code", codes.get(0)), null, address);
        assertEquals(401, reused.getResponse().getStatus());

        MvcResult another = call(post("/api/user/login/recovery"),
                Map.of("mfaToken", startSecondFactor(name, address), "code", codes.get(1)), null, address);
        assertEquals(200, another.getResponse().getStatus());
        assertEquals(8, recoveryCodes.countByUserAndUsedAtIsNull(users.findByUsername(name).orElseThrow()));
    }

    @Test
    void aSecondFactorTokenAllowsOnlyAFewGuesses() throws Exception {
        String address = "203.0.113.14";
        String name = register(address);
        enroll(name, new SoftwareAuthenticator("localhost", ORIGIN), address);
        String mfaToken = startSecondFactor(name, address);

        for (int i = 0; i < 5; i++) {
            assertEquals(401, call(post("/api/user/login/recovery"),
                    Map.of("mfaToken", mfaToken, "code", "AAAA-AAAA-AAAA-AAA" + i), null, address)
                    .getResponse().getStatus());
        }
        MvcResult afterLimit = call(post("/api/user/login/recovery"),
                Map.of("mfaToken", mfaToken, "code", "AAAA-AAAA-AAAA-AAAA"), null, address);
        assertEquals(401, afterLimit.getResponse().getStatus());
        assertEquals(401, call(post("/api/user/login/passkey/options"), Map.of("mfaToken", "made-up-token"), null, address)
                .getResponse().getStatus());
    }

    @Test
    void removingTheLastPasskeyTurnsTheSecondFactorOffAndDeletesRecoveryCodes() throws Exception {
        String address = "203.0.113.15";
        String name = register(address);
        SoftwareAuthenticator device = new SoftwareAuthenticator("localhost", ORIGIN);
        enroll(name, device, address);
        String token = sessionToken(name, device, address);
        long id = body(call(get("/api/passkeys"), null, token, address)).get("passkeys").get(0).get("id").asLong();

        assertEquals(403, call(delete("/api/passkeys/" + id), Map.of("currentPassword", "wrong"), token, address)
                .getResponse().getStatus());
        assertEquals(200, call(delete("/api/passkeys/" + id), Map.of("currentPassword", STRONG), token, address)
                .getResponse().getStatus());

        assertTrue(body(passwordLogin(name, address)).has("token"), "back to password-only sign-in");
        User user = users.findByUsername(name).orElseThrow();
        assertEquals(0, recoveryCodes.countByUserAndUsedAtIsNull(user));
        assertEquals(400, call(post("/api/passkeys/recovery-codes"), Map.of("currentPassword", STRONG),
                bearer(name, address), address).getResponse().getStatus());
    }

    @Test
    void adminCanClearAUsersPasskeysButNotAnAdministrators() throws Exception {
        String address = "203.0.113.16";
        String adminName = unique("boss");
        User admin = new User();
        admin.setUsername(adminName);
        admin.setPassword(encoder.encode(STRONG));
        admin.setRole("ROLE_ADMIN");
        users.save(admin);
        String adminBearer = bearer(adminName, address);

        String member = register(address);
        enroll(member, new SoftwareAuthenticator("localhost", ORIGIN), address);
        long memberId = users.findByUsername(member).orElseThrow().getId();

        JsonNode before = body(call(get("/api/admin/users"), null, adminBearer, address));
        boolean flagged = false;
        for (JsonNode row : before) {
            if (row.get("username").asText().equals(member)) {
                flagged = row.get("mfaEnabled").asBoolean();
            }
        }
        assertTrue(flagged, "admin list shows who has a passkey");

        assertEquals(400, call(delete("/api/admin/users/" + admin.getId() + "/passkeys"), null, adminBearer, address)
                .getResponse().getStatus());
        assertEquals(200, call(delete("/api/admin/users/" + memberId + "/passkeys"), null, adminBearer, address)
                .getResponse().getStatus());

        assertTrue(body(passwordLogin(member, address)).has("token"));
        assertEquals(0, passkeys.countByUser(users.findByUsername(member).orElseThrow()));
    }

    @Test
    void aRegistrationRequestBelongsToTheUserWhoStartedIt() throws Exception {
        String address = "203.0.113.17";
        String alice = register(address);
        String mallory = register(address);
        SoftwareAuthenticator device = new SoftwareAuthenticator("localhost", ORIGIN);

        JsonNode started = body(call(post("/api/passkeys/register/options"), Map.of("currentPassword", STRONG),
                bearer(alice, address), address));
        MvcResult stolen = call(post("/api/passkeys/register/verify"),
                Map.of("ceremonyId", started.get("ceremonyId").asText(),
                        "credential", device.register(started.get("options"))),
                bearer(mallory, address), address);

        assertEquals(400, stolen.getResponse().getStatus());
        assertEquals(0, passkeys.countByUser(users.findByUsername(mallory).orElseThrow()));
    }
}
