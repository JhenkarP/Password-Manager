package com.PasswordManager.Backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.PasswordManager.Backend.model.PasskeyCredential;
import com.PasswordManager.Backend.model.User;

@Repository
public interface PasskeyCredentialRepository extends JpaRepository<PasskeyCredential, Long> {

    List<PasskeyCredential> findByUserOrderByCreatedAtAsc(User user);

    @EntityGraph(attributePaths = "user")
    List<PasskeyCredential> findAllByCredentialId(String credentialId);

    @EntityGraph(attributePaths = "user")
    Optional<PasskeyCredential> findByCredentialId(String credentialId);

    Optional<PasskeyCredential> findByIdAndUser(Long id, User user);

    long countByUser(User user);

    void deleteByUser(User user);
}
