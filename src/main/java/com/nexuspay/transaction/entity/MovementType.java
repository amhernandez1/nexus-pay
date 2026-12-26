package com.nexuspay.transaction.entity;

public enum MovementType {
    DEPOSIT(Direction.CREDIT),
    WITHDRAWAL(Direction.DEBIT),
    TRANSFER_OUT(Direction.DEBIT),
    TRANSFER_IN(Direction.CREDIT);

    public enum Direction {
        CREDIT, DEBIT
    }

    private final Direction direction;

    MovementType(Direction direction) {
        this.direction = direction;
    }

    public Direction direction() {
        return direction;
    }
}
