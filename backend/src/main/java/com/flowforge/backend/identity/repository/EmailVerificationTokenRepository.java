package com.flowforge.backend.identity.repository;

import com.flowforge.backend.identity.entity.EmailVerificationToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, UUID> {

    @Query("select token.userId from EmailVerificationToken token where token.tokenHash = :tokenHash")
    Optional<UUID> findUserIdByTokenHash(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from EmailVerificationToken token where token.tokenHash = :tokenHash")
    Optional<EmailVerificationToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select token from EmailVerificationToken token where token.userId = :userId "
            + "and token.consumedAt is null")
    Optional<EmailVerificationToken> findPendingByUserIdForUpdate(@Param("userId") UUID userId);

    @Modifying
    @Query("delete from EmailVerificationToken token where token.userId = :userId and token.consumedAt is null")
    void deleteUnconsumedByUserId(@Param("userId") UUID userId);
}
