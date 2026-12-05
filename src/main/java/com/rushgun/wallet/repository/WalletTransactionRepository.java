package com.rushgun.wallet.repository;

import com.rushgun.wallet.entity.TransactionStatus;
import com.rushgun.wallet.entity.TransactionType;
import com.rushgun.wallet.entity.WalletTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    @EntityGraph(attributePaths = {"fromWallet", "toWallet"})
    Optional<WalletTransaction> findByOwnerUserIdAndOperationAndIdempotencyKey(
            Long ownerUserId,
            String operation,
            String idempotencyKey
    );

    @EntityGraph(attributePaths = {"fromWallet", "toWallet"})
    Optional<WalletTransaction> findWithWalletsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"fromWallet", "toWallet"})
    Page<WalletTransaction> findAll(Pageable pageable);

    @EntityGraph(attributePaths = {"fromWallet", "toWallet"})
    @Query(
            value = "select t from WalletTransaction t " +
                    "left join t.fromWallet fw left join fw.user fwu " +
                    "left join t.toWallet tw left join tw.user twu " +
                    "where ((" +
                    "  (:direction = 'ALL' and (fwu.id = :userId or twu.id = :userId)) " +
                    "  or (:direction = 'INCOMING' and twu.id = :userId) " +
                    "  or (:direction = 'OUTGOING' and fwu.id = :userId)" +
                    ")) " +
                    "and (:type is null or t.type = :type) " +
                    "and (:fromDate is null or t.createdAt >= :fromDate) " +
                    "and (:toDate is null or t.createdAt <= :toDate)",
            countQuery = "select count(t) from WalletTransaction t " +
                    "left join t.fromWallet fw left join fw.user fwu " +
                    "left join t.toWallet tw left join tw.user twu " +
                    "where ((" +
                    "  (:direction = 'ALL' and (fwu.id = :userId or twu.id = :userId)) " +
                    "  or (:direction = 'INCOMING' and twu.id = :userId) " +
                    "  or (:direction = 'OUTGOING' and fwu.id = :userId)" +
                    ")) " +
                    "and (:type is null or t.type = :type) " +
                    "and (:fromDate is null or t.createdAt >= :fromDate) " +
                    "and (:toDate is null or t.createdAt <= :toDate)"
    )
    Page<WalletTransaction> findHistoryForUser(
            @Param("userId") Long userId,
            @Param("direction") String direction,
            @Param("type") TransactionType type,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"fromWallet", "toWallet"})
    @Query(
            value = "select t from WalletTransaction t " +
                    "where (:type is null or t.type = :type) " +
                    "and (:status is null or t.status = :status) " +
                    "and (:email is null or t.senderEmail = :email or t.recipientEmail = :email)",
            countQuery = "select count(t) from WalletTransaction t " +
                    "where (:type is null or t.type = :type) " +
                    "and (:status is null or t.status = :status) " +
                    "and (:email is null or t.senderEmail = :email or t.recipientEmail = :email)"
    )
    Page<WalletTransaction> findAdminTransactions(
            @Param("type") TransactionType type,
            @Param("status") TransactionStatus status,
            @Param("email") String email,
            Pageable pageable
    );

    @Query("select coalesce(sum(t.amount), 0) from WalletTransaction t " +
            "where t.toWallet.user.id = :userId and t.status = com.rushgun.wallet.entity.TransactionStatus.SUCCESS")
    BigDecimal sumIncomingByUserId(@Param("userId") Long userId);

    @Query("select coalesce(sum(t.amount), 0) from WalletTransaction t " +
            "where t.fromWallet.user.id = :userId and t.status = com.rushgun.wallet.entity.TransactionStatus.SUCCESS")
    BigDecimal sumOutgoingByUserId(@Param("userId") Long userId);

    @Query("select coalesce(sum(t.amount), 0) from WalletTransaction t " +
            "where t.fromWallet.user.id = :userId " +
            "and t.status = com.rushgun.wallet.entity.TransactionStatus.SUCCESS " +
            "and t.createdAt >= :since")
    BigDecimal sumOutgoingSinceByUserId(@Param("userId") Long userId, @Param("since") LocalDateTime since);

    @Query("select count(t) from WalletTransaction t " +
            "left join t.fromWallet fw left join fw.user fwu " +
            "left join t.toWallet tw left join tw.user twu " +
            "where fwu.id = :userId or twu.id = :userId")
    long countTransactionsForUser(@Param("userId") Long userId);
}
