-- V11: cases opened by re-screening after a list update (US-03, FR-LST-04).
-- Such a case has no decision of its own: it says "the counterparty of this past payment now
-- matches this list entry". Exactly one of the two origins is filled in.
alter table review_case alter column decision_id drop not null;
alter table review_case add column list_version   text;
alter table review_case add column list_entry_ref text;
alter table review_case add column list_party     text check (list_party in ('DEBTOR', 'CREDITOR'));
alter table review_case add constraint review_case_one_origin check (
    (decision_id is not null and list_version is null and list_entry_ref is null and list_party is null)
    or (decision_id is null and list_version is not null and list_entry_ref is not null and list_party is not null));

-- One case per payment, party and list entry: a re-delivered event, or the same name found again
-- by a later run, opens nothing new.
create unique index review_case_list_match_uq on review_case (payment_id, list_party, list_version, list_entry_ref)
    where list_version is not null;
