package com.rased.assistant.domain;

/** A corpus file that must not be loaded: not reviewed, changed, or not in the expected format. */
public class CorpusException extends RuntimeException {

    public CorpusException(String message) {
        super(message);
    }
}
