package com.PasswordManager.Backend.controller;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.model.JwtResponse;
import com.PasswordManager.Backend.security.LoginAttemptService;
import com.PasswordManager.Backend.security.LoginRateLimiter;
import com.PasswordManager.Backend.service.UserService;
import com.PasswordManager.Backend.util.JwtUtil;
import com.PasswordManager.Backend.util.PasswordPolicy;
import com.PasswordManager.Backend.util.TokenHasher;
import com.PasswordManager.Backend.util.UserUpdateRequests.ChangeUsername;
import com.PasswordManager.Backend.util.UserUpdateRequests.ChangePassword;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.authentication.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/user")
public class UserController {

    private static final String REFRESH_COOKIE = "refreshToken";
    private static final String INVALID_LOGIN = "Invalid username or password";

    @Autowired
    private AuthenticationManager authenticationManager;
    @Autowired
    private UserService userService;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private BCryptPasswordEncoder passwordEncoder;
    @Autowired
    private LoginAttemptService loginAttempts;
    @Autowired
    private LoginRateLimiter rateLimiter;
    @Value("${COOKIE_SECURE:true}")
    private boolean cookieSecure;

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody User loginUser, HttpServletRequest request, HttpServletResponse response) {
        ResponseEntity<String> limited = limitedResponse("login:" + request.getRemoteAddr());
        if (limited != null) {
            return limited;
        }

        String requestedName = loginUser.getUsername();
        if (requestedName == null || requestedName.isBlank() || loginUser.getPassword() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(INVALID_LOGIN);
        }

        // Locked accounts get the same answer as a wrong password so locks reveal nothing.
        Optional<User> existing = userService.findByUsername(requestedName);
        if (existing.isPresent() && loginAttempts.isLocked(existing.get())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(INVALID_LOGIN);
        }

        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(requestedName, loginUser.getPassword()));

            UserDetails userDetails = (UserDetails) auth.getPrincipal();
            String username = userDetails.getUsername();
            String role = userDetails.getAuthorities().iterator().next().getAuthority();

            User user = userService.findByUsername(username).orElseThrow();

            long now = System.currentTimeMillis();
            user.setTokenIssuedAt(now);
            String token = jwtUtil.generateToken(username, role, now);
            String refreshToken = jwtUtil.generateRefreshToken(username);

            user.setRefreshToken(TokenHasher.hash(refreshToken));
            loginAttempts.resetFailures(user);
            userService.save(user);

            setRefreshCookie(response, refreshToken, Duration.ofDays(7));

            return ResponseEntity.ok(new JwtResponse(token, "Bearer", 15));
        } catch (BadCredentialsException ex) {
            existing.ifPresent(loginAttempts::recordFailure);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(INVALID_LOGIN);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("An unexpected error occurred during login");
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<JwtResponse> refreshToken(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = null;
        Cookie[] cookies = request.getCookies();

        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (REFRESH_COOKIE.equals(cookie.getName())) {
                    refreshToken = cookie.getValue();
                    break;
                }
            }
        }

        if (refreshToken == null || !jwtUtil.validateToken(refreshToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String extractedUsername = jwtUtil.extractUsername(refreshToken);
        User user = userService.findByUsername(extractedUsername).orElse(null);

        if (user == null || !TokenHasher.matches(refreshToken, user.getRefreshToken())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        long now = System.currentTimeMillis();
        user.setTokenIssuedAt(now);
        userService.save(user);

        String newAccessToken = jwtUtil.generateToken(extractedUsername, user.getRole(), now);
        return ResponseEntity.ok(new JwtResponse(newAccessToken, "Bearer", 15));
    }

    @PostMapping("/logout")
    public ResponseEntity<String> logout(HttpServletRequest request, HttpServletResponse response) {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();

        userService.findByUsername(username).ifPresent(user -> {
            user.setRefreshToken(null);
            user.setTokenIssuedAt(null);
            userService.save(user);
        });

        setRefreshCookie(response, "", Duration.ZERO);

        return ResponseEntity.ok("Logged out successfully");
    }

    @PostMapping("/register")
    public ResponseEntity<String> register(@RequestBody User user, HttpServletRequest request) {
        ResponseEntity<String> limited = limitedResponse("register:" + request.getRemoteAddr());
        if (limited != null) {
            return limited;
        }
        if (user.getUsername() == null || user.getUsername().isBlank()) {
            return ResponseEntity.badRequest().body("Username is required.");
        }
        Optional<String> weakness = PasswordPolicy.violation(user.getPassword(), user.getUsername());
        if (weakness.isPresent()) {
            return ResponseEntity.badRequest().body(weakness.get());
        }
        if (userService.findByUsername(user.getUsername()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body("Username already taken");
        }
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setRole("ROLE_USER");
        userService.save(user);
        return ResponseEntity.status(HttpStatus.CREATED).body("User registered successfully");
    }

    @GetMapping("/me")
    public ResponseEntity<User> getCurrentUser() {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        return userService.findUserWithCredentials(username)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).build());
    }

    @PatchMapping("/username")
    public ResponseEntity<?> changeUsername(@RequestBody @Valid ChangeUsername req) {
        String currentUser = SecurityContextHolder.getContext().getAuthentication().getName();
        boolean ok = userService.updateUsername(currentUser, req.getNewUsername());
        return ok ? ResponseEntity.ok("Username updated")
                : ResponseEntity.status(HttpStatus.CONFLICT).body("Username already taken");
    }

    @PatchMapping("/password")
    public ResponseEntity<?> changePassword(@RequestBody @Valid ChangePassword req, HttpServletResponse response) {
        String currentUser = SecurityContextHolder.getContext().getAuthentication().getName();
        ResponseEntity<String> limited = limitedResponse("password:" + currentUser);
        if (limited != null) {
            return limited;
        }
        Optional<String> weakness = PasswordPolicy.violation(req.getNewPassword(), currentUser);
        if (weakness.isPresent()) {
            return ResponseEntity.badRequest().body(weakness.get());
        }
        boolean ok = userService.updatePassword(currentUser, req.getCurrentPassword(), req.getNewPassword());
        if (!ok) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Current password incorrect");
        }
        setRefreshCookie(response, "", Duration.ZERO);
        return ResponseEntity.ok("Password changed");
    }

    @GetMapping("/hello")
    public ResponseEntity<String> hello() {
        return ResponseEntity.ok("Hello");
    }

    private ResponseEntity<String> limitedResponse(String key) {
        if (rateLimiter.tryAcquire(key)) {
            return null;
        }
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(rateLimiter.secondsUntilAvailable(key)))
                .body("Too many attempts. Please try again later.");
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
