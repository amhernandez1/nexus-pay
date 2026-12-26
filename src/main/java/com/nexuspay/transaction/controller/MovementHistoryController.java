package com.nexuspay.transaction.controller;

import com.nexuspay.common.http.PageParameters;
import com.nexuspay.transaction.service.MovementHistoryService;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
public class MovementHistoryController {

    private final MovementHistoryService history;

    public MovementHistoryController(MovementHistoryService history) {
        this.history = history;
    }

    @GetMapping("/api/accounts/{id}/movements")
    public ResponseEntity<?> history(@PathVariable UUID id, Principal principal,
                                     @RequestParam MultiValueMap<String, String> parameters) {
        return PageParameters.respond(parameters, page -> history.history(id, principal, page));
    }
}
