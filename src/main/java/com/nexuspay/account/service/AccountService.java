package com.nexuspay.account.service;

import com.nexuspay.account.dto.AccountPage;
import com.nexuspay.account.dto.AccountResponse;
import com.nexuspay.account.dto.BalanceResponse;
import com.nexuspay.account.entity.Account;
import com.nexuspay.account.repository.AccountRepository;
import com.nexuspay.user.service.UserIdentity;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accounts;
    private final UserIdentity identities;

    public AccountService(AccountRepository accounts, UserIdentity identities) {
        this.accounts = accounts;
        this.identities = identities;
    }

    @Transactional
    public AccountResponse create(Principal principal) {
        Account account = accounts.save(new Account(identities.userId(principal)));
        return new AccountResponse(account.getId(), account.getCurrency(), account.getBalance());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountPage list(Principal principal, PageRequest page) {
        UUID userId = identities.userId(principal);
        return AccountPage.from(accounts.findByUserIdOrderByCreatedAtDescIdDesc(userId, page));
    }

    @Transactional(readOnly = true)
    public void requireOwnership(UUID accountId, Principal principal) {
        if (!accounts.existsByIdAndUserId(accountId, identities.userId(principal))) {
            throw new AccountNotFoundException();
        }
    }

    @Transactional(readOnly = true)
    public BalanceResponse balance(UUID accountId, Principal principal) {
        Account account = accounts.findByIdAndUserId(accountId, identities.userId(principal))
                .orElseThrow(AccountNotFoundException::new);
        return balanceOf(account);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BalanceResponse credit(UUID accountId, BigDecimal amount, Principal principal) {
        Account account = lockOwnedAccount(accountId, principal);
        account.credit(amount);
        return balanceOf(account);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BalanceResponse debit(UUID accountId, BigDecimal amount, Principal principal) {
        Account account = lockOwnedAccount(accountId, principal);
        account.debit(amount);
        return balanceOf(account);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public BalanceResponse transfer(UUID userId, UUID sourceId, UUID targetId, BigDecimal amount) {
        List<Account> locked = accounts.findByIdInOrderByIdAsc(List.of(sourceId, targetId));
        if (locked.size() != 2) {
            throw new AccountNotFoundException();
        }
        boolean sourceFirst = locked.getFirst().getId().equals(sourceId);
        Account source = sourceFirst ? locked.getFirst() : locked.getLast();
        Account target = sourceFirst ? locked.getLast() : locked.getFirst();
        if (!source.getUserId().equals(userId)) {
            throw new AccountNotFoundException();
        }
        source.debit(amount);
        target.credit(amount);
        return balanceOf(source);
    }

    private Account lockOwnedAccount(UUID accountId, Principal principal) {
        return accounts.findForUpdateByIdAndUserId(accountId, identities.userId(principal))
                .orElseThrow(AccountNotFoundException::new);
    }

    private BalanceResponse balanceOf(Account account) {
        return new BalanceResponse(account.getCurrency(), account.getBalance());
    }
}
