-- V15: the assistant's reviewed documents (T-5.2, ADR-0010). Each file of corpus/ is one
-- rag_document; each section of it is one or more rag_chunk rows with text, an embedding
-- (pgvector) and a full-text vector for keyword search. A changed file replaces its chunks.

create table rag_document (
    id               uuid primary key,
    -- e.g. corpus/screening-policy.md; citations name this path and a section.
    source_path      text        not null unique,
    title            text        not null,
    -- SHA-256 of the file, the same value as in corpus/CHECKSUMS.sha256 (reviewed in Git).
    version_checksum text        not null check (version_checksum ~ '^[0-9a-f]{64}$'),
    -- Who may receive text from it (FR-AST-05): ALL, SUPERVISOR or ADMIN.
    access_scope     text        not null check (access_scope in ('ALL', 'SUPERVISOR', 'ADMIN')),
    -- Vectors from two models can't be compared: a new model means loading again.
    embedding_model  text        not null,
    ingested_at      timestamptz not null
);

create table rag_chunk (
    id           uuid primary key,
    document_id  uuid    not null references rag_document (id) on delete cascade,
    -- Order in the document; a long section gives several chunks with the same section.
    position     int     not null,
    -- The section ID from the heading, e.g. 4.2 or R.16; cited as source_path#section.
    section      text    not null,
    heading      text    not null,
    content      text    not null check (length(content) > 0),
    -- 768 numbers: nomic-embed-text, or gemini-embedding-001 cut to 768.
    embedding    vector(768) not null,
    content_tsv  tsvector generated always as
                 (to_tsvector('english', heading || ' ' || content)) stored,
    unique (document_id, position)
);

-- Nearest neighbours by cosine distance (the vector half of the hybrid search, T-5.3).
create index rag_chunk_embedding_idx on rag_chunk using hnsw (embedding vector_cosine_ops);
-- Keyword half: rule names and IDs such as STRUCTURING or R.16 that vectors miss.
create index rag_chunk_tsv_idx on rag_chunk using gin (content_tsv);
