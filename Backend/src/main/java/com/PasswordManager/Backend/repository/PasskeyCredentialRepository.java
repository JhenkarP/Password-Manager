package com.PasswordManager.Backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.PasswordManager.Backend.model.PasskeyCredential;
import com.PasswordManager.Backend.model.User;

/** Database access for passkeys. */
@Repository
public interface PasskeyCredentialRepository extends JpaRepository<PasskeyCredential, Long> {

    /** Lists a user's passkeys, oldest first. */
    List<PasskeyCredential> findByUserOrderByCreatedAtAsc(User user);

    /** Finds all passkeys with a credential id, loading their owners too. */
    @EntityGraph(attributePaths = "user")
    List<PasskeyCredential> findAllByCredentialId(String credentialId);

    /** Finds the passkey with a credential id, loading its owner too. */
    @EntityGraph(attributePaths = "user")
    Optional<PasskeyCredential> findByCredentialId(String credentialId);

    /** Finds a passkey by id, but only if it belongs to the given user. */
    Optional<PasskeyCredential> findByIdAndUser(Long id, User user);

    /** Counts a user's passkeys. */
    long countByUser(User user);

    /** Deletes all of a user's passkeys. */
    void deleteByUser(User user);
}
