package com.rased.intake.adapter.out;

import com.rased.intake.api.PaymentDetails;
import com.rased.intake.domain.AccountMask;
import com.rased.intake.domain.Payment;
import com.rased.intake.domain.PaymentParty;
import com.rased.intake.port.PaymentStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** PostgreSQL storage for payments (table from V5__payments.sql). */
@Repository
class JdbcPaymentStore implements PaymentStore {

    private final JdbcClient jdbc;

    JdbcPaymentStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insert(Payment p) {
        return jdbc.sql("insert into payment (id, idempotency_key, body_hash, end_to_end_id,"
                                + " debtor_name, debtor_account_masked, debtor_country, debtor_customer_id,"
                                + " debtor_birth_year, debtor_nationality,"
                                + " creditor_name, creditor_account_masked, creditor_country, creditor_customer_id,"
                                + " creditor_birth_year, creditor_nationality,"
                                + " amount, currency, remittance_info, channel, requested_execution_date, received_at)"
                                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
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
                                p.creditor().name(),
                                AccountMask.mask(p.creditor().account()),
                                p.creditor().country(),
                                p.creditor().customerId().orElse(null),
                                p.creditor().birthYear().orElse(null),
                                p.creditor().nationality().orElse(null),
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
                .query(JdbcPaymentStore::toDetails)
                .optional();
    }

    private static PaymentDetails toDetails(ResultSet rs, int row) throws SQLException {
        return new PaymentDetails(
                rs.getObject("id", UUID.class),
                rs.getString("end_to_end_id"),
                detailsParty(rs, "debtor_"),
                detailsParty(rs, "creditor_"),
                rs.getBigDecimal("amount"),
                rs.getString("currency"),
                Optional.ofNullable(rs.getString("remittance_info")),
                rs.getString("channel"),
                rs.getTimestamp("received_at").toInstant());
    }

    private static PaymentDetails.Party detailsParty(ResultSet rs, String prefix) throws SQLException {
        return new PaymentDetails.Party(
                rs.getString(prefix + "name"),
                rs.getString(prefix + "account_masked"),
                rs.getString(prefix + "country"),
                Optional.ofNullable(rs.getObject(prefix + "birth_year", Integer.class)),
                Optional.ofNullable(rs.getString(prefix + "nationality")));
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
