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

/** Database access for recovery codes. */
@Repository
public interface RecoveryCodeRepository extends JpaRepository<RecoveryCode, Long> {

    /** Finds a user's recovery code by its hash, only if it has not been used. */
    Optional<RecoveryCode> findByUserAndCodeHashAndUsedAtIsNull(User user, String codeHash);

    /** Counts a user's recovery codes that have not been used. */
    long countByUserAndUsedAtIsNull(User user);

    /** Deletes all of a user's recovery codes. */
    void deleteByUser(User user);

    /** Atomically claims a code; returns 0 when another request already used it. */
    @Modifying
    @Query("update RecoveryCode c set c.usedAt = :now where c.id = :id and c.usedAt is null")
    int markUsed(@Param("id") Long id, @Param("now") Instant now);
}
