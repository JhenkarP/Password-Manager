package com.PasswordManager.Backend.controller;

import java.util.List;
import java.util.Optional;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.security.MfaService;
import com.PasswordManager.Backend.service.UserService;
import com.PasswordManager.Backend.util.PasswordPolicy;
import com.PasswordManager.Backend.util.UserUpdateRequests.ResetPassword;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserService userService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final MfaService mfaService;

    public AdminController(UserService userService, BCryptPasswordEncoder passwordEncoder, MfaService mfaService) {
        this.userService = userService;
        this.passwordEncoder = passwordEncoder;
        this.mfaService = mfaService;
    }

    @GetMapping("/users")
    public ResponseEntity<List<User>> getAllUsersWithCredentials() {
        List<User> users = userService.getAllUsers();
        users.forEach(user -> user.setMfaEnabled(mfaService.isEnabled(user)));
        return ResponseEntity.ok(users);
    }

    @DeleteMapping("/users/{id}/passkeys")
    public ResponseEntity<String> resetUserPasskeys(@PathVariable Long id) {
        Optional<User> target = userService.findById(id);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found.");
        }
        if (!"ROLE_USER".equals(target.get().getRole())) {
            return ResponseEntity.badRequest()
                    .body("Administrator passkeys are reset from the server settings.");
        }
        mfaService.resetAll(target.get());
        return ResponseEntity.ok("Passkeys and recovery codes removed.");
    }

    @PostMapping("/add-user")
    public ResponseEntity<?> createUser(@RequestBody User user) {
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
        User savedUser = userService.save(user);
        return new ResponseEntity<>(savedUser, HttpStatus.CREATED);
    }

    @PatchMapping("/users/{id}/password")
    public ResponseEntity<String> resetUserPassword(
            @PathVariable Long id, @RequestBody @Valid ResetPassword request) {
        Optional<User> target = userService.findById(id);
        if (target.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("User not found.");
        }
        if (!"ROLE_USER".equals(target.get().getRole())) {
            return ResponseEntity.badRequest()
                    .body("Administrator passwords are reset from the server settings.");
        }
        Optional<String> weakness = PasswordPolicy.violation(request.getNewPassword(), target.get().getUsername());
        if (weakness.isPresent()) {
            return ResponseEntity.badRequest().body(weakness.get());
        }
        userService.resetPassword(target.get(), request.getNewPassword());
        return ResponseEntity.ok("Password reset. The user was signed out everywhere.");
    }

    @DeleteMapping("/delete-user/{id}")
    public ResponseEntity<String> deleteUser(@PathVariable Long id) {
        userService.deleteUserById(id);
        return ResponseEntity.ok("User deleted successfully.");

    }

    @DeleteMapping("/delete-credential/{userId}/{credId}")
    public ResponseEntity<String> deleteCredentialFromUser(
            @PathVariable Long userId,
            @PathVariable Long credId) {
        boolean deleted = userService.deleteCredentialFromUser(userId, credId);
        if (deleted) {
            return ResponseEntity.ok("Credential deleted successfully.");
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Credential not found or not associated with user.");
        }
    }

}