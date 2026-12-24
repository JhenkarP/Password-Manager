package com.PasswordManager.Backend.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.PasswordManager.Backend.model.RecoveryCode;
import com.PasswordManager.Backend.model.User;

@Repository
public interface RecoveryCodeRepository extends JpaRepository<RecoveryCode, Long> {

    Optional<RecoveryCode> findByUserAndCodeHashAndUsedAtIsNull(User user, String codeHash);

    long countByUserAndUsedAtIsNull(User user);

    void deleteByUser(User user);

    /** Atomically claims a code; returns 0 when another request already used it. */
    @Modifying
    @Query("update RecoveryCode c set c.usedAt = :now where c.id = :id and c.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") Instant now);
}
