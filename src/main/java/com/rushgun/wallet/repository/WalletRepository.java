package com.rushgun.wallet.repository;

import com.rushgun.wallet.entity.Wallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    @Query("select w.id from Wallet w where w.user.id = :userId")
    Optional<Long> findWalletIdByUserId(@Param("userId") Long userId);

    @EntityGraph(attributePaths = "user")
    Optional<Wallet> findByUserId(Long userId);

    @EntityGraph(attributePaths = "user")
    Optional<Wallet> findWithUserById(Long id);

    @Override
    @EntityGraph(attributePaths = "user")
    Page<Wallet> findAll(Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.user.id = :userId")
    Optional<Wallet> findByUserIdForUpdate(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id = :id")
    Optional<Wallet> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id in :ids order by w.id asc")
    List<Wallet> lockWallets(@Param("ids") Collection<Long> ids);
}
