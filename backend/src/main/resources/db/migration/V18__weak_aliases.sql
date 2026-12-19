-- V18: aliases the list marks as weak (OFAC "weak", UN "Low" quality). They are kept with the
-- entry and shown to analysts, but not screened on their own (OFAC FAQ 124). Rows written before
-- this migration are all screened aliases.
alter table list_alias add column weak boolean not null default false;
