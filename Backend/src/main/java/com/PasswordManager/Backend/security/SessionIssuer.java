package com.PasswordManager.Backend.security;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.PasswordManager.Backend.model.JwtResponse;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.service.UserService;
import com.PasswordManager.Backend.util.JwtUtil;
import com.PasswordManager.Backend.util.TokenHasher;

import jakarta.servlet.http.HttpServletResponse;

/** Starts and ends sessions: access token in the body, refresh token in a hardened cookie. */
@Component
public class SessionIssuer {

    private static final String REFRESH_COOKIE = "refreshToken";

    private final JwtUtil jwtUtil;
    private final UserService userService;
    private final LoginAttemptService loginAttempts;
    private final boolean cookieSecure;

    public SessionIssuer(
            JwtUtil jwtUtil,
            UserService userService,
            LoginAttemptService loginAttempts,
            @Value("${COOKIE_SECURE:true}") boolean cookieSecure) {
        this.jwtUtil = jwtUtil;
        this.userService = userService;
        this.loginAttempts = loginAttempts;
        this.cookieSecure = cookieSecure;
    }

    public JwtResponse issue(User user, HttpServletResponse response) {
        long now = System.currentTimeMillis();
        user.setTokenIssuedAt(now);
        String token = jwtUtil.generateToken(user.getUsername(), user.getRole(), now);
        String refreshToken = jwtUtil.generateRefreshToken(user.getUsername());

        user.setRefreshToken(TokenHasher.hash(refreshToken));
        loginAttempts.resetFailures(user);
        userService.save(user);

        setRefreshCookie(response, refreshToken, Duration.ofDays(7));
        return new JwtResponse(token, "Bearer", 15);
    }

    public void clearRefreshCookie(HttpServletResponse response) {
        setRefreshCookie(response, "", Duration.ZERO);
    }

    private void setRefreshCookie(HttpServletResponse response, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
