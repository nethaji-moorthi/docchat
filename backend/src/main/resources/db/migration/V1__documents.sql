CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE document (
    id             uuid PRIMARY KEY,
    session_id     uuid NOT NULL,
    file_name      text NOT NULL,
    content_type   text NOT NULL,
    size_bytes     bigint NOT NULL,
    status         text NOT NULL CHECK (status IN ('PROCESSING', 'READY', 'FAILED')),
    error          text,
    page_count     int,
    extracted_text text,
    created_at     timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX document_session_idx ON document (session_id, created_at);

-- id, content, metadata and embedding are the columns Spring AI's PgVectorStore reads and writes.
-- document_id is worked out from the metadata, so deleting a document also deletes its chunks.
CREATE TABLE vector_store (
    id          uuid PRIMARY KEY,
    content     text NOT NULL,
    metadata    jsonb NOT NULL,
    embedding   vector(768) NOT NULL,
    document_id uuid NOT NULL GENERATED ALWAYS AS ((metadata ->> 'documentId')::uuid) STORED
                REFERENCES document (id) ON DELETE CASCADE
);

CREATE INDEX vector_store_document_idx ON vector_store (document_id);
CREATE INDEX vector_store_embedding_idx ON vector_store USING hnsw (embedding vector_cosine_ops);
