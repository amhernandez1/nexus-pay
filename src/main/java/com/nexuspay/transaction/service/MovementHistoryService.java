package com.nexuspay.transaction.service;

import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.MovementHistoryPage;
import com.nexuspay.transaction.repository.MovementRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.util.UUID;

@Service
public class MovementHistoryService {

    private final AccountService accounts;
    private final MovementRepository movements;

    public MovementHistoryService(AccountService accounts, MovementRepository movements) {
        this.accounts = accounts;
        this.movements = movements;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MovementHistoryPage history(UUID accountId, Principal principal, PageRequest page) {
        accounts.requireOwnership(accountId, principal);
        return MovementHistoryPage.from(
                movements.findByAccountIdOrderByCreatedAtDescIdDesc(accountId, page));
    }
}
