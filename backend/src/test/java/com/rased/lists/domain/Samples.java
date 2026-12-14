package com.rased.lists.domain;

import java.io.IOException;
import java.io.InputStream;

/** Reads sample list files from src/test/resources/lists. */
public final class Samples {

    private Samples() {}

    public static byte[] read(String name) throws IOException {
        try (InputStream in = Samples.class.getResourceAsStream("/lists/" + name)) {
            if (in == null) {
                throw new IOException("missing sample " + name);
            }
            return in.readAllBytes();
        }
    }
}
