package com.meonjeobom.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccountRepo extends JpaRepository<Account, Long> {
    Optional<Account> findByKindAndPhone(Account.Kind kind, String phone);
    List<Account> findByKindAndDong(Account.Kind kind, String dong);
}
