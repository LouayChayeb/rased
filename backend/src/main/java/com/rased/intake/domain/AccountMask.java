package com.rased.intake.domain;

/**
 * Hides an account number except its first and last four characters (FR-CAS-07, AC-US-17.1):
 * {@code TN5904018104004942712345} becomes {@code TN59 •••• 2345}. The dots are always four, so
 * the masked form doesn't reveal the number's length. Numbers of eight characters or fewer keep
 * only their last two: {@code •••• 45}.
 */
public final class AccountMask {

    private static final int KEEP = 4;
    private static final String HIDDEN = "••••";

    private AccountMask() {}

    public static String mask(String account) {
        String compact = account.replaceAll("\\s+", "");
        int n = compact.length();
        if (n <= 2 * KEEP) {
            return HIDDEN + " " + compact.substring(Math.max(0, n - 2));
        }
        return compact.substring(0, KEEP) + " " + HIDDEN + " " + compact.substring(n - KEEP);
    }
}
