-- V6: transactional outbox (US-06, ADR-0008).
-- A decision and its event are written in the same transaction, so an event can't be lost
-- if the app stops right after the commit. A relay publishes pending rows to Kafka and stamps
-- published_at. Rows are kept (not deleted) so publishing can be checked afterwards.

create table outbox_event (
    id            uuid primary key,
    topic         text        not null,
    event_key     text        not null,
    -- json, not jsonb: json keeps the text exactly as written, so the Kafka message is the
    -- same compact JSON the app produced (jsonb would reformat it and reorder keys).
    payload       json        not null,
    created_at    timestamptz not null,
    published_at  timestamptz
);

-- The relay only looks at pending rows, oldest first.
create index outbox_event_pending_idx on outbox_event (created_at) where published_at is null;
