package com.PasswordManager.Backend.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/** The response to a successful sign-in: the access token, its type, and how many minutes it lasts. */
@Data
@AllArgsConstructor
public class JwtResponse {
    private String token;
    private String type;
    private long expiresIn;
}
