package com.nexuspay.transaction.service;

import com.nexuspay.account.dto.BalanceResponse;
import com.nexuspay.account.entity.MonetaryRules;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransactionResponse;
import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.dto.TransferResponse;
import com.nexuspay.transaction.entity.Movement;
import com.nexuspay.transaction.entity.MovementType;
import com.nexuspay.transaction.repository.MovementRepository;
import com.nexuspay.transaction.repository.TransferRepository;
import com.nexuspay.user.service.UserIdentity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class TransactionService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    private final AccountService accounts;
    private final MovementRepository movements;
    private final TransferRepository transfers;
    private final UserIdentity identities;

    public TransactionService(AccountService accounts, MovementRepository movements,
                              TransferRepository transfers, UserIdentity identities) {
        this.accounts = accounts;
        this.movements = movements;
        this.transfers = transfers;
        this.identities = identities;
    }

    @Transactional(rollbackFor = Exception.class)
    public TransactionResponse deposit(TransactionRequest request, Principal principal) {
        BalanceResponse balance = accounts.credit(request.accountId(), request.amount(), principal);
        return recordMovement(request, MovementType.DEPOSIT, balance);
    }

    @Transactional(rollbackFor = Exception.class)
    public TransactionResponse withdraw(TransactionRequest request, Principal principal) {
        BalanceResponse balance = accounts.debit(request.accountId(), request.amount(), principal);
        return recordMovement(request, MovementType.WITHDRAWAL, balance);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public TransferResponse transfer(TransferRequest request, String key, Principal principal) {
        if (key == null || !IDEMPOTENCY_KEY.matcher(key).matches()) {
            throw new InvalidTransferException("Idempotency-Key", "La clave de idempotencia es obligatoria y debe tener un formato válido.");
        }
        if (request.sourceAccountId().equals(request.targetAccountId())) {
            throw new InvalidTransferException("targetAccountId", "Las cuentas de origen y destino deben ser distintas.");
        }
        BigDecimal amount = MonetaryRules.normalizeOperationAmount(request.amount());
        TransferRequest normalized = new TransferRequest(request.sourceAccountId(), request.targetAccountId(), amount);
        UUID userId = identities.userId(principal);
        UUID transferId = UUID.randomUUID();

        if (!transfers.reserve(userId, key, normalized, transferId)) {
            return transfers.findOriginal(userId, key, normalized).orElseThrow(IdempotencyConflictException::new);
        }

        BalanceResponse balance = accounts.transfer(userId, request.sourceAccountId(), request.targetAccountId(), amount);
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        TransferResponse result = new TransferResponse(transferId, request.sourceAccountId(), request.targetAccountId(),
                amount, balance.currency(), createdAt, balance.balance());
        transfers.insert(result);
        movements.save(new Movement(result.sourceAccountId(), MovementType.TRANSFER_OUT, amount,
                result.currency(), transferId, createdAt));
        movements.save(new Movement(result.targetAccountId(), MovementType.TRANSFER_IN, amount,
                result.currency(), transferId, createdAt));
        return result;
    }

    private TransactionResponse recordMovement(TransactionRequest request, MovementType type, BalanceResponse balance) {
        Movement movement = movements.save(new Movement(request.accountId(), type, request.amount(), balance.currency()));
        return new TransactionResponse(movement.getId(), movement.getAccountId(), movement.getType(),
                movement.getAmount(), movement.getCurrency(), movement.getCreatedAt(), balance.balance());
    }
}
