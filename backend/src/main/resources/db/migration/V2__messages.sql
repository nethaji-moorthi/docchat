CREATE TABLE message (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id uuid NOT NULL,
    role       text NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content    text NOT NULL,
    -- The passages an answer cited, as shown to the visitor
    sources    jsonb NOT NULL DEFAULT '[]',
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX message_session_idx ON message (session_id, id);
