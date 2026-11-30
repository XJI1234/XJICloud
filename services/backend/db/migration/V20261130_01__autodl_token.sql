BEGIN;

CREATE TABLE IF NOT EXISTS autodl_token (
    id uuid PRIMARY KEY,
    name varchar(128) NOT NULL,
    token varchar(512) NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    CONSTRAINT uq_autodl_token_name UNIQUE (name)
);

COMMIT;
