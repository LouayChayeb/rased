-- V5: payments received for screening (US-05, US-07, FR-INT-01, FR-INT-03).
-- The idempotency key is unique: a retry finds the first payment instead of creating a second.
-- Accounts are stored masked only (first and last four characters). Keeping the full number,
-- encrypted, for the case screen comes with US-17.

create table payment (
    id                        uuid primary key,
    idempotency_key           text          not null unique
                                            check (length(idempotency_key) between 8 and 128),
    body_hash                 char(64)      not null,
    end_to_end_id             text          not null,
    debtor_name               text          not null,
    debtor_account_masked     text          not null,
    debtor_country            char(2)       not null,
    debtor_customer_id        text,
    debtor_birth_year         integer,
    debtor_nationality        char(2),
    creditor_name             text          not null,
    creditor_account_masked   text          not null,
    creditor_country          char(2)       not null,
    creditor_customer_id      text,
    creditor_birth_year       integer,
    creditor_nationality      char(2),
    amount                    numeric(19, 4) not null check (amount > 0),
    currency                  char(3)       not null,
    remittance_info           text,
    channel                   text          not null check (channel in ('TRANSFER', 'WALLET', 'CARD')),
    requested_execution_date  date,
    received_at               timestamptz   not null
);
create index payment_received_at_idx on payment (received_at);
