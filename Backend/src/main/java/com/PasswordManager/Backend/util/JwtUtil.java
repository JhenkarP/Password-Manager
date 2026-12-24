package com.PasswordManager.Backend.util;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.PasswordManager.Backend.model.User;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;

/** Creates and checks the signed tokens that keep users signed in. */
@Component
public class JwtUtil {
    private static final long EXPIRATION_TIME = 1000 * 60 * 15; // 15 minutes
    private static final long TOKEN_ISSUED_AT_GRACE_WINDOW_MS = 2000; // 2 seconds
    private static final String RETIRED_DEFAULT_SECRET = "super-secret-key-which-is-long-enough-to-be-secure";

    private final SecretKey signingKey;

    /** Builds the signing key from JWT_SECRET and refuses to start if the secret is missing, short or the retired default. */
    public JwtUtil(@Value("${JWT_SECRET:}") String secret) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32 || RETIRED_DEFAULT_SECRET.equals(secret)) {
            throw new IllegalStateException("JWT_SECRET must be a unique secret of at least 32 characters");
        }
        signingKey = Keys.hmacShaKeyFor(keyBytes);
    }

    /** Creates a short-lived access token for the user, issued now. */
    public String generateToken(String username, String role) {
        return generateToken(username, role, System.currentTimeMillis());
    }

    /** Creates an access token that carries the username and role and expires 15 minutes after the given time. */
    public String generateToken(String username, String role, long issuedAtMillis) {
        Date issuedAt = new Date(issuedAtMillis);
        Date expiration = new Date(issuedAtMillis + EXPIRATION_TIME);

        return Jwts.builder()
                .subject(username)
                .claim("role", role)
                .issuedAt(issuedAt)
                .expiration(expiration)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /** Reads the username from a token. Throws if the token is invalid or expired. */
    public String extractUsername(String token) {
        return extractClaims(token).getSubject();
    }

    /** Reads the role from a token. Throws if the token is invalid or expired. */
    public String extractRole(String token) {
        return extractClaims(token).get("role", String.class);
    }

    /** Reads the time a token was issued, in epoch milliseconds. Throws if the token is invalid or expired. */
    public long extractIssuedAt(String token) {
        return extractClaims(token).getIssuedAt().getTime();
    }

    /** Checks only that a token is correctly signed and not expired. */
    public boolean validateToken(String token) {
        try {
            extractClaims(token);
            return true;
        } catch (JwtException e) {
            System.out.println("Invalid token");
            return false;
        }
    }

    /**
     * Checks a token for a specific user: it must be validly signed, not expired, and not older than
     * the user's latest sign-in or password change (apart from a 2 second grace window).
     */
    public boolean validateToken(String token, User user) {
        try {
            Claims claims = extractClaims(token);
            long tokenIat = claims.getIssuedAt().getTime();
            Long latestIat = user.getTokenIssuedAt();

            if (latestIat != null && (tokenIat + TOKEN_ISSUED_AT_GRACE_WINDOW_MS) < latestIat) {
                System.out.println("Token rejected: the user signed in again or changed their password");
                return false;
            }

            if (claims.getExpiration().before(new Date())) {
                System.out.println("Token rejected: expired");
                return false;
            }

            return true;
        } catch (JwtException e) {
            System.out.println("Invalid token");
            return false;
        }
    }

    /** Creates the refresh token that lets a user get new access tokens for 7 days. */
    public String generateRefreshToken(String username) {
        return Jwts.builder()
                .subject(username)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000)) // 7 days
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /** Verifies the token's signature and expiry and returns its contents. Throws if either check fails. */
    private Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
