-- V9: clear/escalate with a comment (US-14) and four-eyes approval of risky actions (US-15).

-- Optimistic locking: each status change adds 1; an update that expects an old version changes
-- nothing, so two people acting on the same case at once can't both win.
alter table review_case add column version integer not null default 0;

-- Every clear or escalate, with its reason. Written once, never changed.
create table case_action (
    id        uuid primary key,
    case_id   uuid        not null references review_case (id),
    action    text        not null check (action in ('CLEAR', 'ESCALATE')),
    actor     text        not null check (length(actor) > 0),
    -- AC-US-14.1: a reason in words is required.
    comment   text        not null check (length(btrim(comment)) > 0 and length(comment) <= 2000),
    risky     boolean     not null,
    at        timestamptz not null
);
create index case_action_by_case_idx on case_action (case_id, at);

create trigger case_action_immutable before update or delete on case_action
    for each row execute function rased_refuse_change();

-- A risky action waiting for, or given, a second person's decision.
create table approval (
    id             uuid primary key,
    case_id        uuid        not null references review_case (id),
    case_action_id uuid        not null unique references case_action (id),
    proposed       text        not null check (proposed in ('CLEAR', 'ESCALATE')),
    maker          text        not null,
    requested_at   timestamptz not null,
    checker        text,
    result         text        check (result in ('APPROVE', 'REJECT')),
    comment        text        check (comment is null or (length(btrim(comment)) > 0 and length(comment) <= 2000)),
    decided_at     timestamptz,
    -- Four-eyes in the database too (FR-CAS-04): whatever the code does, maker and checker differ.
    constraint approval_four_eyes check (checker is null or checker <> maker),
    -- Decided all at once: checker, result, comment and time together, or none of them.
    constraint approval_decided_together check (
        (checker is null and result is null and comment is null and decided_at is null)
        or (checker is not null and result is not null and comment is not null and decided_at is not null))
);
create index approval_pending_idx on approval (requested_at) where result is null;

-- An approval may be decided once (pending -> decided) and never changed or deleted afterwards.
create function rased_approval_decide_once() returns trigger
    language plpgsql as
$$
begin
    if tg_op = 'DELETE' or old.result is not null then
        raise exception 'approval % is final: % refused', old.id, tg_op using errcode = 'restrict_violation';
    end if;
    if new.id <> old.id or new.case_id <> old.case_id or new.case_action_id <> old.case_action_id
        or new.proposed <> old.proposed or new.maker <> old.maker or new.requested_at <> old.requested_at then
        raise exception 'approval %: only the decision may be added', old.id using errcode = 'restrict_violation';
    end if;
    return new;
end;
$$;

create trigger approval_decide_once before update or delete on approval
    for each row execute function rased_approval_decide_once();
