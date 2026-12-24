package com.PasswordManager.Backend.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A passkey registered by a user, stored as its public key and usage details. */
@Entity
@Table(name = "passkey_credential")
@Getter
@Setter
public class PasskeyCredential {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    /** Base64url credential id supplied by the authenticator. */
    @Column(nullable = false, unique = true, length = 1024)
    private String credentialId;

    /** Base64url COSE public key. Only the public half is ever stored. */
    @Column(nullable = false, columnDefinition = "text")
    private String publicKeyCose;

    @Column(nullable = false)
    private long signatureCount;

    @Column(nullable = false, length = 100)
    private String nickname;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant lastUsedAt;
}
