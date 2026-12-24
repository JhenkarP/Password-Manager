package com.PasswordManager.Backend.security;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.service.UserService;
import com.PasswordManager.Backend.util.JwtUtil;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Signs a request in when it carries a valid, current bearer token. */
@Order(1)
public class SecurityFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final MyUserDetailsService userDetailsService;
    private final UserService userService;

    /** Receives what the filter needs to read tokens and load users. */
    public SecurityFilter(JwtUtil jwtUtil, MyUserDetailsService userDetailsService, @Lazy UserService userService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.userService = userService;
    }

    /** Reads the bearer token, if any, and continues the request signed in or anonymous. */
    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            try {
                authenticate(token, request);
            } catch (JwtException | IllegalArgumentException ex) {
                // Expired or malformed tokens simply leave the request unauthenticated (401).
            }
        }

        filterChain.doFilter(request, response);
    }

    /** Signs the request in when the token is valid and newer than the user's last sign-in or password change. */
    private void authenticate(String token, HttpServletRequest request) {
        String username = jwtUtil.extractUsername(token);

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            User user = userService.findByUsername(username).orElse(null);

            if (user != null && jwtUtil.validateToken(token, user)) {
                UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userDetails, null, userDetails.getAuthorities());
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        }
    }
}
