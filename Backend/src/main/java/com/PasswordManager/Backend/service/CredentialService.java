package com.PasswordManager.Backend.service;

import com.PasswordManager.Backend.model.Credential;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.CredentialRepository;
import com.PasswordManager.Backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Business rules for saved credentials: add, change, list and delete, limited to the owner. */
@Service
public class CredentialService {

    private final CredentialRepository credentialRepository;
    private final UserRepository userRepository;

    /** Receives the repositories used to store credentials and find their owners. */
    public CredentialService(CredentialRepository credentialRepository, UserRepository userRepository) {
        this.credentialRepository = credentialRepository;
        this.userRepository = userRepository;
    }

    /** Saves a new credential for the user. Fails if they already have one for the same service. */
    public Credential addCredential(Credential credential, String username) {
        User user = getUserOrThrow(username);
        Optional<Credential> dup = credentialRepository.findByUserAndServiceName(user, credential.getServiceName());
        if (dup.isPresent())
            throw new RuntimeException("Credential already exists for this site.");

        credential.setUser(user);
        return credentialRepository.save(credential);
    }

    /** Updates the service name, username and password of a credential. Users can only change their own. */
    @Transactional
    public Credential changeCredential(Credential req, String username) {
        Credential credential = credentialRepository.findById(req.getId())
                .orElseThrow(() -> new RuntimeException("Credential not found"));
        if (!credential.getUser().getUsername().equals(username))
            throw new RuntimeException("Unauthorized: You can only update your own credentials");

        credential.setServiceName(req.getServiceName());
        credential.setUsername(req.getUsername());
        credential.setPassword(req.getPassword());
        return credential;
    }

    /** Returns all credentials saved by the user. */
    public List<Credential> getUserCredentials(String username) {
        return credentialRepository.findByUser(getUserOrThrow(username));
    }

    /** Deletes a credential. Users can only delete their own. */
    public void deleteCredential(Long credentialId, String username) {
        Credential credential = credentialRepository.findById(credentialId)
                .orElseThrow(() -> new RuntimeException("Credential not found"));
        if (!credential.getUser().getUsername().equals(username))
            throw new RuntimeException("Unauthorized: You can only delete your own credentials");
        credentialRepository.delete(credential);
    }

    /** Finds the user by username or fails when they do not exist. */
    private User getUserOrThrow(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
    }
}
