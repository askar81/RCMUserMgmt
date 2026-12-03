-- The audit log. IDs come from the producing service, so redelivered events are ignored.
CREATE TABLE activity (
    id          VARCHAR(36)  PRIMARY KEY,
    type        VARCHAR(40)  NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    actor       VARCHAR(200) NOT NULL,
    message     TEXT         NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_activity_occurred_at ON activity (occurred_at DESC);
