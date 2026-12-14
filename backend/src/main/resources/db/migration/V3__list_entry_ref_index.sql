-- V3: lets the list-versions screen compare two versions by list reference quickly (US-04).
create index list_entry_version_ref_idx on list_entry (list_version_id, source_ref);
