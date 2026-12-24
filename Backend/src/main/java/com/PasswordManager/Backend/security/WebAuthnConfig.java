package com.PasswordManager.Backend.security;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.yubico.webauthn.RelyingParty;
import com.yubico.webauthn.data.RelyingPartyIdentity;

/** Configures the WebAuthn library with this site's name and allowed browser origins. */
@Configuration
public class WebAuthnConfig {

    /**
     * The relying-party id must be the site's host name (for example "localhost"), and the origins must
     * match what the browser shows, including scheme and port.
     */
    @Bean
    public RelyingParty relyingParty(
            PasskeyRegistry registry,
            @Value("${WEBAUTHN_RP_ID:localhost}") String rpId,
            @Value("${WEBAUTHN_RP_NAME:Secure Vault}") String rpName,
            @Value("${WEBAUTHN_ORIGINS:https://localhost,http://localhost:5173}") String origins) {
        Set<String> allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return RelyingParty.builder()
                .identity(RelyingPartyIdentity.builder().id(rpId.trim()).name(rpName).build())
                .credentialRepository(registry)
                .origins(allowedOrigins)
                .build();
    }
}
