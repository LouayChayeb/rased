package com.rased.assistant.domain;

/**
 * The model could not answer: not running, too slow, out of free quota, or an answer that could
 * not be read. The assistant then says so; it never guesses an answer without the model.
 */
public class ModelUnavailableException extends RuntimeException {

    public ModelUnavailableException(String message) {
        super(message);
    }

    public ModelUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
