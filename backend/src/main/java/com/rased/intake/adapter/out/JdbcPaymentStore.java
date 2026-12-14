package com.rased.intake.adapter.out;

import com.rased.intake.api.KnownParty;
import com.rased.intake.api.PaymentDetails;
import com.rased.intake.domain.AccountMask;
import com.rased.intake.domain.Payment;
import com.rased.intake.domain.PaymentParty;
import com.rased.intake.port.PaymentStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL storage for payments (table from V5__payments.sql). */
@Repository
class JdbcPaymentStore implements PaymentStore {

    private static final String DEBTOR = "debtor_";
    private static final String CREDITOR = "creditor_";

    private static final Logger LOG = LoggerFactory.getLogger(JdbcPaymentStore.class);

    private final JdbcClient jdbc;
    private final AccountCipher cipher;

    JdbcPaymentStore(JdbcClient jdbc, AccountCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public boolean insert(Payment p) {
        return jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id,"
                                + " debtor_name, debtor_account_masked, debtor_country, debtor_customer_id,"
                                + " debtor_birth_year, debtor_nationality, debtor_account_enc,"
                                + " creditor_name, creditor_account_masked, creditor_country, creditor_customer_id,"
                                + " creditor_birth_year, creditor_nationality, creditor_account_enc,"
                                + " amount, currency, remittance_info, channel, requested_execution_date, received_at)"
                                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                                + " on conflict (idempotency_key) do nothing")
                        .params(
                                p.id(),
                                p.idempotencyKey(),
                                p.bodyHash(),
                                p.endToEndId(),
                                p.debtor().name(),
                                AccountMask.mask(p.debtor().account()),
                                p.debtor().country(),
                                p.debtor().customerId().orElse(null),
                                p.debtor().birthYear().orElse(null),
                                p.debtor().nationality().orElse(null),
                                cipher.encrypt(p.debtor().account(), context(p.id(), DEBTOR)),
                                p.creditor().name(),
                                AccountMask.mask(p.creditor().account()),
                                p.creditor().country(),
                                p.creditor().customerId().orElse(null),
                                p.creditor().birthYear().orElse(null),
                                p.creditor().nationality().orElse(null),
                                cipher.encrypt(p.creditor().account(), context(p.id(), CREDITOR)),
                                p.instructedAmount().amount(),
                                p.instructedAmount().currency().getCurrencyCode(),
                                p.remittanceInformation().orElse(null),
                                p.channel().name(),
                                p.requestedExecutionDate().orElse(null),
                                Timestamp.from(p.receivedAt()))
                        .update()
                == 1;
    }

    @Override
    public Optional<StoredPayment> findByKey(String idempotencyKey) {
        return jdbc.sql("select * from payment where idempotency_key = ?")
                .param(idempotencyKey)
                .query(JdbcPaymentStore::toStored)
                .optional();
    }

    @Override
    public Optional<PaymentDetails> findDetails(UUID paymentId) {
        return jdbc.sql("select * from payment where id = ?")
                .param(paymentId)
                .query(this::toDetails)
                .optional();
    }

    private PaymentDetails toDetails(ResultSet rs, int row) throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        return new PaymentDetails(
                id,
                rs.getString("end_to_end_id"),
                detailsParty(rs, DEBTOR, id),
                detailsParty(rs, CREDITOR, id),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                Optional.ofNullable(rs.getString("remittance_info")),
                rs.getString("channel"),
                rs.getTimestamp("received_at").toInstant());
    }

    private PaymentDetails.Party detailsParty(ResultSet rs, String prefix, UUID paymentId) throws SQLException {
        return new PaymentDetails.Party(
                rs.getString(prefix + "name"),
                rs.getString(prefix + "account_masked"),
                fullAccount(rs.getBytes(prefix + "account_enc"), context(paymentId, prefix)),
                rs.getString(prefix + "country"),
                Optional.ofNullable(rs.getObject(prefix + "birth_year", Integer.class)),
                Optional.ofNullable(rs.getString(prefix + "nationality")));
    }

    @Override
    public List<KnownParty> partiesSeenSince(Instant since) {
        // Both sides of every payment, then one row per distinct party: its latest payment.
        return jdbc.sql("select distinct on (name, birth_year, nationality)"
                        + " name, birth_year, nationality, payment_id, role, received_at from ("
                        + "  select debtor_name as name, debtor_birth_year as birth_year,"
                        + "   debtor_nationality as nationality, id as payment_id, 'DEBTOR' as role, received_at"
                        + "  from payment where received_at >= ?"
                        + "  union all"
                        + "  select creditor_name, creditor_birth_year, creditor_nationality, id, 'CREDITOR', received_at"
                        + "  from payment where received_at >= ?) parties"
                        + " order by name, birth_year, nationality, received_at desc")
                .params(Timestamp.from(since), Timestamp.from(since))
                .query((rs, row) -> new KnownParty(
                        rs.getString("name"),
                        Optional.ofNullable(rs.getObject("birth_year", Integer.class)),
                        Optional.ofNullable(rs.getString("nationality")),
                        rs.getObject("payment_id", UUID.class),
                        rs.getString("role"),
                        rs.getTimestamp("received_at").toInstant()))
                .list();
    }

    /** Payments stored before V10 have no encrypted number; a broken one is reported, not shown. */
    private Optional<String> fullAccount(byte[] stored, String context) {
        if (stored == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(cipher.decrypt(stored, context));
        } catch (IllegalStateException e) {
            LOG.warn("payment.account.unreadable context={}", context);
            return Optional.empty();
        }
    }

    /** Binds a ciphertext to its payment and party, so it can't be moved to another row. */
    private static String context(UUID paymentId, String prefix) {
        return paymentId + ":" + prefix;
    }

    private static StoredPayment toStored(ResultSet rs, int row) throws SQLException {
        return new StoredPayment(
                rs.getObject("id", UUID.class),
                rs.getString("body_hash"),
                party(rs, "debtor_"),
                party(rs, "creditor_"));
    }

    private static PaymentParty party(ResultSet rs, String prefix) throws SQLException {
        return new PaymentParty(
                rs.getString(prefix + "name"),
                rs.getString(prefix + "account_masked"),
                rs.getString(prefix + "country"),
                Optional.ofNullable(rs.getString(prefix + "customer_id")),
                Optional.ofNullable(rs.getObject(prefix + "birth_year", Integer.class)),
                Optional.ofNullable(rs.getString(prefix + "nationality")));
    }
}
