package com.PasswordManager.Backend;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** A tiny software passkey: real EC P-256 keys, signed challenges, and "none" attestation. */
final class SoftwareAuthenticator {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final String rpId;
    private final String origin;
    private final byte[] credentialId;
    private final KeyPair keyPair;
    private String userHandle;
    private int counter;

    SoftwareAuthenticator(String rpId, String origin) {
        this(rpId, origin, randomBytes(32), newKeyPair());
    }

    private SoftwareAuthenticator(String rpId, String origin, byte[] credentialId, KeyPair keyPair) {
        this.rpId = rpId;
        this.origin = origin;
        this.credentialId = credentialId;
        this.keyPair = keyPair;
    }

    /** Same credential id, but a different private key, as an attacker's forgery would have. */
    SoftwareAuthenticator forgery() {
        SoftwareAuthenticator forged = new SoftwareAuthenticator(rpId, origin, credentialId, newKeyPair());
        forged.userHandle = userHandle;
        return forged;
    }

    String credentialId() {
        return B64.encodeToString(credentialId);
    }

    /** Answers a registration request and returns the credential JSON the browser would send back. */
    ObjectNode register(JsonNode options) throws Exception {
        JsonNode publicKey = options.has("publicKey") ? options.get("publicKey") : options;
        userHandle = publicKey.get("user").get("id").asText();

        byte[] clientData = clientData("webauthn.create", publicKey.get("challenge").asText());
        ECPublicKey pub = (ECPublicKey) keyPair.getPublic();

        ByteArrayOutputStream credentialData = new ByteArrayOutputStream();
        credentialData.write(new byte[16]); // AAGUID
        credentialData.write(new byte[] {(byte) (credentialId.length >> 8), (byte) credentialId.length});
        credentialData.write(credentialId);
        credentialData.write(coseKey(pub));

        ByteArrayOutputStream authData = new ByteArrayOutputStream();
        authData.write(sha256(rpId.getBytes(StandardCharsets.UTF_8)));
        authData.write(0x45); // user present + user verified + attested credential data
        authData.write(new byte[] {0, 0, 0, 0});
        authData.write(credentialData.toByteArray());

        ByteArrayOutputStream attestation = new ByteArrayOutputStream();
        Cbor.mapHeader(attestation, 3);
        Cbor.text(attestation, "fmt");
        Cbor.text(attestation, "none");
        Cbor.text(attestation, "attStmt");
        Cbor.mapHeader(attestation, 0);
        Cbor.text(attestation, "authData");
        Cbor.bytes(attestation, authData.toByteArray());

        ObjectNode response = JSON.createObjectNode();
        response.put("clientDataJSON", B64.encodeToString(clientData));
        response.put("attestationObject", B64.encodeToString(attestation.toByteArray()));
        return credential(response);
    }

    /** Answers a sign-in request and returns the credential JSON the browser would send back. */
    ObjectNode assertion(JsonNode options) throws Exception {
        JsonNode publicKey = options.has("publicKey") ? options.get("publicKey") : options;
        byte[] clientData = clientData("webauthn.get", publicKey.get("challenge").asText());

        counter++;
        ByteArrayOutputStream authData = new ByteArrayOutputStream();
        authData.write(sha256(rpId.getBytes(StandardCharsets.UTF_8)));
        authData.write(0x05); // user present + user verified
        authData.write(new byte[] {(byte) (counter >> 24), (byte) (counter >> 16), (byte) (counter >> 8), (byte) counter});

        ByteArrayOutputStream signed = new ByteArrayOutputStream();
        signed.write(authData.toByteArray());
        signed.write(sha256(clientData));
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(keyPair.getPrivate());
        signature.update(signed.toByteArray());

        ObjectNode response = JSON.createObjectNode();
        response.put("clientDataJSON", B64.encodeToString(clientData));
        response.put("authenticatorData", B64.encodeToString(authData.toByteArray()));
        response.put("signature", B64.encodeToString(signature.sign()));
        if (userHandle != null) {
            response.put("userHandle", userHandle);
        }
        return credential(response);
    }

    private ObjectNode credential(ObjectNode response) {
        ObjectNode credential = JSON.createObjectNode();
        credential.put("id", credentialId());
        credential.put("rawId", credentialId());
        credential.put("type", "public-key");
        credential.set("response", response);
        credential.set("clientExtensionResults", JSON.createObjectNode());
        return credential;
    }

    private byte[] clientData(String type, String challenge) throws Exception {
        ObjectNode data = JSON.createObjectNode();
        data.put("type", type);
        data.put("challenge", challenge);
        data.put("origin", origin);
        data.put("crossOrigin", false);
        return JSON.writeValueAsBytes(data);
    }

    private static byte[] coseKey(ECPublicKey key) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Cbor.mapHeader(out, 5);
        Cbor.integer(out, 1);
        Cbor.integer(out, 2); // key type: EC2
        Cbor.integer(out, 3);
        Cbor.integer(out, -7); // algorithm: ES256
        Cbor.integer(out, -1);
        Cbor.integer(out, 1); // curve: P-256
        Cbor.integer(out, -2);
        Cbor.bytes(out, fixed32(key.getW().getAffineX()));
        Cbor.integer(out, -3);
        Cbor.bytes(out, fixed32(key.getW().getAffineY()));
        return out.toByteArray();
    }

    private static byte[] fixed32(BigInteger value) {
        byte[] raw = value.toByteArray();
        byte[] out = new byte[32];
        int copy = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - copy, out, 32 - copy, copy);
        return out;
    }

    private static KeyPair newKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    private static byte[] sha256(byte[] data) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }

    /** The few CBOR shapes a passkey response needs. */
    private static final class Cbor {
        static void integer(ByteArrayOutputStream out, long value) {
            if (value >= 0) {
                head(out, 0, value);
            } else {
                head(out, 1, -1 - value);
            }
        }

        static void bytes(ByteArrayOutputStream out, byte[] value) {
            head(out, 2, value.length);
            out.writeBytes(value);
        }

        static void text(ByteArrayOutputStream out, String value) {
            byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
            head(out, 3, utf8.length);
            out.writeBytes(utf8);
        }

        static void mapHeader(ByteArrayOutputStream out, int entries) {
            head(out, 5, entries);
        }

        private static void head(ByteArrayOutputStream out, int majorType, long value) {
            int type = majorType << 5;
            if (value < 24) {
                out.write(type | (int) value);
            } else if (value < 256) {
                out.write(type | 24);
                out.write((int) value);
            } else {
                out.write(type | 25);
                out.write((int) (value >> 8));
                out.write((int) value);
            }
        }
    }
}
