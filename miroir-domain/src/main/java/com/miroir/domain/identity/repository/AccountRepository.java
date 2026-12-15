package com.miroir.domain.identity.repository;

import com.miroir.domain.identity.model.Account;
import java.util.Optional;

public interface AccountRepository {
    Optional<Account> findById(String role, String id);

    Optional<Account> findByEmail(String role, String email);

    void save(Account account);
}
