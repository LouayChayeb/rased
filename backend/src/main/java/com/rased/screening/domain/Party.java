package com.rased.screening.domain;

import com.rased.shared.name.NormalizedName;
import java.util.Objects;
import java.util.Optional;

/**
 * The person or company on a payment that is screened (debtor or creditor).
 *
 * @param name the normalised name
 * @param birthYear year of birth when the payment gives one
 * @param nationality ISO 3166 alpha-2 code (e.g. {@code TN}) when the payment gives one
 */
public record Party(NormalizedName name, Optional<Integer> birthYear, Optional<String> nationality) {

    public Party {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(birthYear, "birthYear");
        Objects.requireNonNull(nationality, "nationality");
    }

    public static Party named(NormalizedName name) {
        return new Party(name, Optional.empty(), Optional.empty());
    }
}
