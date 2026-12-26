package com.nexuspay.account.controller;

import com.nexuspay.account.entity.BalanceLimitExceededException;
import com.nexuspay.account.entity.InsufficientFundsException;
import com.nexuspay.account.entity.InvalidAmountException;
import com.nexuspay.account.entity.MonetaryRules;
import com.nexuspay.account.service.AccountNotFoundException;
import com.nexuspay.common.dto.ApiError;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AccountExceptionHandler {

    @ExceptionHandler(AccountNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiError accountNotFound() {
        return new ApiError("ACCOUNT_NOT_FOUND", "Cuenta no encontrada.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError invalidAccountId() {
        return new ApiError("INVALID_INPUT", "El identificador de la cuenta debe ser un UUID.", List.of("id"));
    }

    @ExceptionHandler(InvalidAmountException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiError invalidAmount() {
        String message = "El importe debe ser positivo, de hasta " + MonetaryRules.MAX_OPERATION_AMOUNT
                + " y con máximo dos decimales.";
        return new ApiError("INVALID_INPUT", message, List.of("amount"));
    }

    @ExceptionHandler(InsufficientFundsException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError insufficientFunds() {
        return new ApiError("INSUFFICIENT_FUNDS", "Saldo insuficiente.");
    }

    @ExceptionHandler(BalanceLimitExceededException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ApiError balanceLimitExceeded() {
        return new ApiError("BALANCE_LIMIT_EXCEEDED", "El abono supera el saldo máximo permitido.");
    }
}
