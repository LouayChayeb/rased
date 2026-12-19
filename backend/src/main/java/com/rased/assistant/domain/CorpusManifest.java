package com.rased.assistant.domain;

import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code corpus/CHECKSUMS.sha256}, the reviewed list of documents the assistant may quote, in
 * the format {@code sha256sum} writes: {@code <64 hex>  <file name>}. A file that is not listed,
 * or whose bytes don't match, is never loaded (LLM04, data poisoning).
 */
public final class CorpusManifest {

    private static final Pattern LINE = Pattern.compile("^([0-9a-f]{64}) [ *]([A-Za-z0-9._-]+\\.md)$");

    private final Map<String, String> checksums;

    private CorpusManifest(Map<String, String> checksums) {
        this.checksums = Collections.unmodifiableMap(checksums);
    }

    public static CorpusManifest parse(String text) {
        var checksums = new LinkedHashMap<String, String>();
        int n = 0;
        for (String raw : text.split("\n", -1)) {
            n++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            var m = LINE.matcher(line);
            if (!m.matches()) {
                throw new CorpusException("CHECKSUMS.sha256 line " + n + " is not '<sha256>  <file>.md'");
            }
            if (checksums.put(m.group(2), m.group(1)) != null) {
                throw new CorpusException("CHECKSUMS.sha256 lists " + m.group(2) + " twice");
            }
        }
        return new CorpusManifest(checksums);
    }

    /** File name → expected SHA-256 (lower-case hex), in the manifest's order. */
    public Map<String, String> files() {
        return checksums;
    }

    /**
     * @return the file's checksum, which then is the document's version
     * @throws CorpusException if the file is not listed or its bytes changed
     */
    public String verify(String file, byte[] content) {
        String expected = checksums.get(file);
        if (expected == null) {
            throw new CorpusException(file + " is not in CHECKSUMS.sha256");
        }
        String actual = sha256(content);
        if (!actual.equals(expected)) {
            throw new CorpusException(file + " changed after review: SHA-256 " + actual.substring(0, 12)
                    + "..., CHECKSUMS.sha256 says " + expected.substring(0, 12) + "...");
        }
        return actual;
    }

    public static String sha256(byte[] content) {
        try {
            return HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256").digest(content));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("every JVM has SHA-256", e);
        }
    }
}
