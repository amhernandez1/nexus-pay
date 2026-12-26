package com.nexuspay.account.controller;

import com.nexuspay.account.dto.BalanceResponse;
import com.nexuspay.account.service.AccountService;
import com.nexuspay.common.dto.ApiError;
import com.nexuspay.common.http.PageParameters;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(Principal principal, CsrfToken csrf, @RequestParam Map<String, String> parameters,
                                    @RequestBody(required = false) Map<String, ?> body) {
        boolean hasBusinessParameters = parameters.keySet().stream()
                .anyMatch(name -> !name.equals(csrf.getParameterName()));
        if (hasBusinessParameters || (body != null && !body.isEmpty())) {
            return ResponseEntity.badRequest().body(new ApiError("INVALID_INPUT",
                    "La creación de cuentas no admite parámetros de negocio."));
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(accounts.create(principal));
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> list(Principal principal, @RequestParam MultiValueMap<String, String> parameters) {
        return PageParameters.respond(parameters, page -> accounts.list(principal, page));
    }

    @GetMapping("/{id}/balance")
    public BalanceResponse balance(@PathVariable UUID id, Principal principal) {
        return accounts.balance(id, principal);
    }
}
