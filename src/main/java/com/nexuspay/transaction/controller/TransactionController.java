package com.nexuspay.transaction.controller;

import com.nexuspay.common.dto.ApiError;
import com.nexuspay.transaction.dto.TransactionRequest;
import com.nexuspay.transaction.dto.TransactionResponse;
import com.nexuspay.transaction.dto.TransferRequest;
import com.nexuspay.transaction.dto.TransferResponse;
import com.nexuspay.transaction.service.IdempotencyConflictException;
import com.nexuspay.transaction.service.InvalidTransferException;
import com.nexuspay.transaction.service.TransactionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping(value = "/api/transactions", consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.APPLICATION_JSON_VALUE)
public class TransactionController {

    private final TransactionService transactions;

    public TransactionController(TransactionService transactions) {
        this.transactions = transactions;
    }

    @PostMapping("/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse deposit(@Valid @RequestBody TransactionRequest request, Principal principal) {
        return transactions.deposit(request, principal);
    }

    @PostMapping("/withdrawals")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse withdraw(@Valid @RequestBody TransactionRequest request, Principal principal) {
        return transactions.withdraw(request, principal);
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(@Valid @RequestBody TransferRequest request,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     Principal principal) {
        return transactions.transfer(request, key, principal);
    }

    @ExceptionHandler(InvalidTransferException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError invalidTransfer(InvalidTransferException exception) {
        return new ApiError("INVALID_INPUT", exception.getMessage(), List.of(exception.getField()));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError idempotencyConflict() {
        return new ApiError("IDEMPOTENCY_CONFLICT", "La clave ya se utilizó con otra solicitud.");
    }
}
