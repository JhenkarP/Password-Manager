package com.PasswordManager.Backend.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import com.PasswordManager.Backend.model.Credential;
import com.PasswordManager.Backend.model.User;

/** Database access for saved credentials. */
public interface CredentialRepository extends JpaRepository<Credential, Long> {
    /** Finds a user's credential for a given service, used to prevent duplicates. */
    Optional<Credential> findByUserAndServiceName(User user, String serviceName);

    /** Lists all credentials saved by a user. */
    List<Credential> findByUser(User user);
}