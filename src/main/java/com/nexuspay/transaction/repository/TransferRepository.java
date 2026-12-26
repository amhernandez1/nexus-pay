package com.nexuspay.transaction.repository;

import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.dto.TransferResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class TransferRepository {

    private final JdbcTemplate jdbc;

    public TransferRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean reserve(UUID userId, String key, TransferRequest request, UUID transferId) {
        int inserted = jdbc.update("""
                INSERT INTO idempotency_keys
                    (user_id, idempotency_key, source_account_id, target_account_id, amount, transfer_id)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, idempotency_key) DO NOTHING
                """, userId, key, request.sourceAccountId(), request.targetAccountId(), request.amount(), transferId);
        return inserted == 1;
    }

    public Optional<TransferResponse> findOriginal(UUID userId, String key, TransferRequest request) {
        return jdbc.query("""
                SELECT t.id, t.source_account_id, t.target_account_id, t.amount, t.currency, t.created_at, t.source_balance
                FROM idempotency_keys k
                JOIN transfers t ON t.id = k.transfer_id
                WHERE k.user_id = ? AND k.idempotency_key = ?
                  AND k.source_account_id = ? AND k.target_account_id = ? AND k.amount = ?
                """, (row, index) -> new TransferResponse(
                row.getObject("id", UUID.class),
                row.getObject("source_account_id", UUID.class),
                row.getObject("target_account_id", UUID.class),
                row.getBigDecimal("amount"),
                row.getString("currency"),
                row.getObject("created_at", OffsetDateTime.class).toInstant(),
                row.getBigDecimal("source_balance")),
                userId, key, request.sourceAccountId(), request.targetAccountId(), request.amount()).stream().findFirst();
    }

    public void insert(TransferResponse transfer) {
        jdbc.update("""
                INSERT INTO transfers (id, source_account_id, target_account_id, amount, currency, created_at, source_balance)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, transfer.transferId(), transfer.sourceAccountId(), transfer.targetAccountId(), transfer.amount(),
                transfer.currency(), transfer.createdAt().atOffset(ZoneOffset.UTC), transfer.resultingBalance());
    }
}
