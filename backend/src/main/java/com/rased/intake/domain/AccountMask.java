package com.rased.intake.domain;

/**
 * Hides an account number except its first and last four characters (FR-CAS-07):
 * {@code TN5904018104004942712345} becomes {@code TN59****************2345}. Short numbers keep
 * only their last two characters.
 */
public final class AccountMask {

    private static final int KEEP = 4;

    private AccountMask() {}

    public static String mask(String account) {
        String compact = account.replace(" ", "");
        int n = compact.length();
        if (n <= 2 * KEEP) {
            return "*".repeat(Math.max(0, n - 2)) + compact.substring(Math.max(0, n - 2));
        }
        return compact.substring(0, KEEP) + "*".repeat(n - 2 * KEEP) + compact.substring(n - KEEP);
    }
}
