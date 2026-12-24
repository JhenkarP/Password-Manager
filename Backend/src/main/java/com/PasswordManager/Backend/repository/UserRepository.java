package com.PasswordManager.Backend.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import com.PasswordManager.Backend.model.User;

/** Database access for users. */
@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    /** Looks up a user by username. */
    Optional<User> findByUsername(String username);

    /** Tells whether a username is already taken. */
    boolean existsByUsername(String username);

    /** Finds every user with the given role, such as ROLE_ADMIN. */
    List<User> findByRole(String role);

    /** Finds the user that owns a WebAuthn user handle. */
    Optional<User> findByWebauthnUserHandle(String webauthnUserHandle);

    /** Looks up a user by username and loads their saved credentials in the same query. */
    @EntityGraph(attributePaths = "credentials")
    Optional<User> findWithCredentialsByUsername(String username);
}
