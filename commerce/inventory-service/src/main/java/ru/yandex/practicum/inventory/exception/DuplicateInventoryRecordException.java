package ru.yandex.practicum.inventory.exception;

public class DuplicateInventoryRecordException extends RuntimeException {

    public DuplicateInventoryRecordException(String message) {
        super(message);
    }
}
