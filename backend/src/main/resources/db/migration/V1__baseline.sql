-- V1: baseline. Flyway applies files in version order and records them in
-- flyway_schema_history. Never edit this file after it is merged: add V2, V3...
--
-- pgvector stores embeddings for the RAG assistant (ADR-0010).
create extension if not exists vector;
