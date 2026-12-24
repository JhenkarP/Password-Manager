package com.PasswordManager.Backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;

/** A user account: sign-in details, session and lockout state, and the user's saved credentials. */
@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(nullable = false)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    @Column(nullable = false)
    private String role;

    @Column(length = 500)
    @JsonIgnore
    private String refreshToken;

    @Column(name = "token_issued_at")
    @JsonIgnore
    private Long tokenIssuedAt;

    @Column(name = "failed_login_attempts", nullable = false, columnDefinition = "integer default 0")
    @JsonIgnore
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    @JsonIgnore
    private Long lockedUntil;

    @Column(name = "webauthn_user_handle", length = 128)
    @JsonIgnore
    private String webauthnUserHandle;

    /** Filled in by the admin API only; not stored. */
    @Transient
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private boolean mfaEnabled;

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private List<Credential> credentials = new ArrayList<>();
}
