package com.nexuspay.transaction.service;

public class InvalidTransferException extends RuntimeException {

    private final String field;

    public InvalidTransferException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
