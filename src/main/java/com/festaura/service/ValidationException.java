package com.festaura.service;

/** Thrown by services when user input or a business rule rejects an action; message is user-facing. */
public class ValidationException extends RuntimeException {

    public ValidationException(String message) {
        super(message);
    }
}
