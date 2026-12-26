package com.nexuspay.account.dto;

import com.nexuspay.account.entity.Account;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AccountPage(
        List<Item> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {
    public record Item(UUID id, String currency, BigDecimal balance, Instant createdAt) {
    }

    public static AccountPage from(Page<Account> accounts) {
        List<Item> content = accounts.stream()
                .map(account -> new Item(account.getId(), account.getCurrency(), account.getBalance(), account.getCreatedAt()))
                .toList();
        int page = accounts.getNumber();
        int totalPages = accounts.getTotalPages();
        return new AccountPage(content, page, accounts.getSize(), accounts.getTotalElements(),
                totalPages, page == 0, page >= totalPages - 1);
    }
}
