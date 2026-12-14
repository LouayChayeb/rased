package com.rased.lists.domain;

import java.util.List;

/** Turns the bytes of one list file into entries. Implementations are pure (no I/O besides the bytes). */
public interface ListParser {

    ListSource source();

    /**
     * Parses a complete list file.
     *
     * @throws ListParseException if the file is malformed or contains no entries
     */
    List<ListEntry> parse(byte[] file);
}
