package com.rased.lists.domain;

/** The downloaded file is not a valid list (bad XML, no entries, missing required fields). */
public class ListParseException extends RuntimeException {

    public ListParseException(String message) {
        super(message);
    }

    public ListParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
