package com.rased.lists.port;

import com.rased.lists.domain.ListSource;

/** Downloads the current file of a list from its official source. */
public interface ListFileFetcher {

    /**
     * @throws ListFetchException on network error, timeout, non-200 answer or oversized file
     */
    FetchedFile fetch(ListSource source);

    record FetchedFile(byte[] content, String sourceUrl) {}

    class ListFetchException extends RuntimeException {
        public ListFetchException(String message) {
            super(message);
        }

        public ListFetchException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
