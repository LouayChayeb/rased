-- V10: full account numbers, encrypted by the application (US-17, FR-CAS-07).
-- AES-256-GCM with a key that never reaches the database (AccountCipher). The masked copy stays
-- for every screen and export except the case screen. Rows stored before V10 have no full number.
alter table payment add column debtor_account_enc bytea;
alter table payment add column creditor_account_enc bytea;
