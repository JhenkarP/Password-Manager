package com.PasswordManager.Backend.service;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;
import com.PasswordManager.Backend.security.MfaService;

import jakarta.transaction.Transactional;

/** Business rules for users: lookup, rename, password change and reset, session revocation, and deletion. */
@Service
public class UserService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final MfaService mfaService;

    /** Receives the repository, password encoder and passkey service this service uses. */
    public UserService(UserRepository userRepository, BCryptPasswordEncoder passwordEncoder, MfaService mfaService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.mfaService = mfaService;
    }

    /** Saves a new user or the changes made to an existing one. */
    public User save(User user) {
        return userRepository.save(user);
    }

    /** Looks up a user by username. */
    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    /** Looks up a user by username and loads their saved credentials along with it. */
    public Optional<User> findUserWithCredentials(String username) {
        return userRepository.findWithCredentialsByUsername(username);
    }

    /** Looks up a user by id. */
    public Optional<User> findById(Long id) {
        return userRepository.findById(id);
    }

    /** Returns every user, for the admin page. */
    public List<User> getAllUsers() {
        return userRepository.findAll();
    }

    /** Deletes a user along with their passkeys, recovery codes and saved credentials. */
    public void deleteUserById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User not found"));
        mfaService.resetAll(user);
        userRepository.delete(user);
    }

    /** Renames a user. Returns false when the new username is already taken. */
    public boolean updateUsername(String currentUsername, String newUsername) {
        if (userRepository.existsByUsername(newUsername))
            return false;
        User user = userRepository.findByUsername(currentUsername)
                .orElseThrow(() -> new RuntimeException("User not found"));
        user.setUsername(newUsername);
        userRepository.save(user);
        return true;
    }

    /**
     * Changes a user's password after checking the current one, and signs them out everywhere.
     * Returns false when the current password is wrong.
     */
    public boolean updatePassword(String username, String currentRaw, String newRaw) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        if (!passwordEncoder.matches(currentRaw, user.getPassword()))
            return false;
        user.setPassword(passwordEncoder.encode(newRaw));
        revokeSessions(user);
        userRepository.save(user);
        return true;
    }

    /** Sets a new password for a regular account, signs it out everywhere, and clears any lock. */
    public void resetPassword(User user, String newRaw) {
        user.setPassword(passwordEncoder.encode(newRaw));
        revokeSessions(user);
        user.setFailedLoginAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);
    }

    /** Ends every session of the user: drops the refresh token and invalidates earlier access tokens. */
    private void revokeSessions(User user) {
        user.setRefreshToken(null);
        user.setTokenIssuedAt(System.currentTimeMillis());
    }

    /** Removes one saved credential from a user. Returns false when the user has no such credential. */
    @Transactional
    public boolean deleteCredentialFromUser(Long userId, Long credId) {
        User user = findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));
        return user.getCredentials().removeIf(c -> c.getId().equals(credId));
    }

    /** Returns when the user's newest session started, in epoch milliseconds, or 0 for an unknown user. */
    public Long getLatestIssuedAt(String username) {
        return userRepository.findByUsername(username)
                .map(User::getTokenIssuedAt)
                .orElse(0L);
    }

    /** Records when the user's newest session started; access tokens issued before it stop working. */
    public void updateTokenIssuedAt(String username, long newIssuedAt) {
        userRepository.findByUsername(username).ifPresent(user -> {
            user.setTokenIssuedAt(newIssuedAt);
            userRepository.save(user);
        });
    }
}
