package com.PasswordManager.Backend.model;

import com.PasswordManager.Backend.security.VaultPasswordConverter;
import com.PasswordManager.Backend.util.PwdStrengthUtil;
import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** A saved credential: a service, a username, and an encrypted password. */
@Entity
@Getter
@Setter
public class Credential extends Audit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String serviceName;
    private String username;
    @Convert(converter = VaultPasswordConverter.class)
    @Column(columnDefinition = "text")
    private String password;

    /** Strength details computed from the password each time the credential is sent to the browser. */
    @Transient
    @JsonProperty("pswdStrength")
    public List<String> getPswdStrength() {
        return PwdStrengthUtil.analyze(password);
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    @JsonBackReference
    private User user;
}
