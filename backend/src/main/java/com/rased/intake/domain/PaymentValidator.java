package com.rased.intake.domain;

import com.rased.intake.domain.PaymentDraft.MoneyDraft;
import com.rased.intake.domain.PaymentDraft.PartyDraft;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Checks a received payment (FR-INT-04): required fields, lengths, a positive amount with no more
 * decimals than its currency allows, a known ISO 4217 currency, ISO 3166 countries, a known
 * channel. Every problem is reported at once, so a channel can fix them all in one go. An invalid
 * payment is rejected and never screened, and never passed.
 *
 * <p>Limits follow ISO 20022 where it has one (end-to-end id 35, name 140, IBAN 34).
 */
public final class PaymentValidator {

    static final int END_TO_END_MAX = 35;
    static final int NAME_MAX = 140;
    static final int ACCOUNT_MAX = 34;
    static final int REMITTANCE_MAX = 140;
    static final int CUSTOMER_ID_MAX = 64;
    static final int AMOUNT_DIGITS_MAX = 15;

    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());
    private static final Pattern AMOUNT = Pattern.compile("[0-9]{1,15}(\\.[0-9]{1,3})?");
    private static final Pattern ACCOUNT = Pattern.compile("[A-Za-z0-9 ]+");

    /** The problems with this draft; empty when it is valid. */
    public List<FieldError> validate(PaymentDraft d) {
        var errors = new ArrayList<FieldError>();
        if (d == null) {
            errors.add(new FieldError("", "body is required"));
            return errors;
        }
        text(errors, "endToEndId", d.endToEndId(), END_TO_END_MAX, true);
        party(errors, "debtor", d.debtor());
        party(errors, "creditor", d.creditor());
        money(errors, d.instructedAmount());
        text(errors, "remittanceInformation", d.remittanceInformation(), REMITTANCE_MAX, false);
        if (blank(d.channel())) {
            errors.add(new FieldError("channel", "is required"));
        } else if (channel(d.channel()).isEmpty()) {
            errors.add(new FieldError("channel", "must be one of TRANSFER, WALLET, CARD"));
        }
        if (d.requestedExecutionDate() != null
                && date(d.requestedExecutionDate()).isEmpty()) {
            errors.add(new FieldError("requestedExecutionDate", "must be a date like 2026-03-03"));
        }
        return errors;
    }

    /** Builds the payment from a draft that {@link #validate} accepted. */
    public Payment toPayment(PaymentDraft d, UUID id, String idempotencyKey, Instant receivedAt) {
        List<FieldError> errors = validate(d);
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("draft is invalid: " + errors);
        }
        MoneyDraft m = d.instructedAmount();
        return new Payment(
                id,
                idempotencyKey,
                d.endToEndId().strip(),
                toParty(d.debtor()),
                toParty(d.creditor()),
                new Money(new BigDecimal(m.amount()), Currency.getInstance(m.currency())),
                Optional.ofNullable(d.remittanceInformation()).filter(s -> !s.isBlank()),
                channel(d.channel()).orElseThrow(),
                Optional.ofNullable(d.requestedExecutionDate()).flatMap(PaymentValidator::date),
                receivedAt);
    }

    private static PaymentParty toParty(PartyDraft p) {
        return new PaymentParty(
                p.name().strip(),
                p.account().replace(" ", ""),
                p.country(),
                Optional.ofNullable(p.customerId()).filter(s -> !s.isBlank()),
                Optional.ofNullable(p.birthYear()),
                Optional.ofNullable(p.nationality()));
    }

    private static void party(List<FieldError> errors, String path, PartyDraft p) {
        if (p == null) {
            errors.add(new FieldError(path, "is required"));
            return;
        }
        text(errors, path + ".name", p.name(), NAME_MAX, true);
        text(errors, path + ".account", p.account(), ACCOUNT_MAX, true);
        if (!blank(p.account()) && !ACCOUNT.matcher(p.account()).matches()) {
            errors.add(new FieldError(path + ".account", "may contain only letters, digits and spaces"));
        }
        country(errors, path + ".country", p.country(), true);
        text(errors, path + ".customerId", p.customerId(), CUSTOMER_ID_MAX, false);
        if (p.birthYear() != null && (p.birthYear() < 1900 || p.birthYear() > 2100)) {
            errors.add(new FieldError(path + ".birthYear", "must be between 1900 and 2100"));
        }
        country(errors, path + ".nationality", p.nationality(), false);
    }

    private static void money(List<FieldError> errors, MoneyDraft m) {
        if (m == null) {
            errors.add(new FieldError("instructedAmount", "is required"));
            return;
        }
        Currency currency = null;
        if (blank(m.currency())) {
            errors.add(new FieldError("instructedAmount.currency", "is required"));
        } else {
            currency = currency(m.currency());
            if (currency == null) {
                errors.add(new FieldError("instructedAmount.currency", "must be a known ISO 4217 code like TND"));
            }
        }
        if (blank(m.amount())) {
            errors.add(new FieldError("instructedAmount.amount", "is required"));
        } else if (!AMOUNT.matcher(m.amount()).matches()) {
            errors.add(new FieldError(
                    "instructedAmount.amount",
                    "must be a positive decimal string with at most " + AMOUNT_DIGITS_MAX
                            + " digits before the point and 3 after, like \"4900.000\""));
        } else {
            BigDecimal amount = new BigDecimal(m.amount());
            if (amount.signum() <= 0) {
                errors.add(new FieldError("instructedAmount.amount", "must be greater than 0"));
            } else if (currency != null
                    && amount.stripTrailingZeros().scale() > Math.max(0, currency.getDefaultFractionDigits())) {
                errors.add(new FieldError(
                        "instructedAmount.amount",
                        "has more decimals than " + currency.getCurrencyCode() + " allows ("
                                + currency.getDefaultFractionDigits() + ")"));
            }
        }
    }

    private static void text(List<FieldError> errors, String field, String value, int max, boolean required) {
        if (blank(value)) {
            if (required) {
                errors.add(new FieldError(field, "is required"));
            }
        } else if (value.strip().length() > max) {
            errors.add(new FieldError(field, "must be at most " + max + " characters"));
        }
    }

    private static void country(List<FieldError> errors, String field, String value, boolean required) {
        if (value == null) {
            if (required) {
                errors.add(new FieldError(field, "is required"));
            }
        } else if (!COUNTRIES.contains(value)) {
            errors.add(new FieldError(field, "must be an ISO 3166 alpha-2 code like TN"));
        }
    }

    private static Currency currency(String code) {
        if (!code.matches("[A-Z]{3}")) {
            return null;
        }
        try {
            return Currency.getInstance(code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Optional<Channel> channel(String value) {
        for (Channel c : Channel.values()) {
            if (c.name().equals(value)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    private static Optional<LocalDate> date(String value) {
        try {
            return Optional.of(LocalDate.parse(value));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
