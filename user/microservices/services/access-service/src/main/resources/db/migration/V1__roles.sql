-- Roles and the permissions each grants. The permission catalog itself lives in code (PermissionCatalog).
CREATE TABLE role (
    id          VARCHAR(50)  PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    description TEXT         NOT NULL,
    color       VARCHAR(20)  NOT NULL,
    locked      BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order  INT          NOT NULL
);

CREATE TABLE role_permission (
    role_id       VARCHAR(50)  NOT NULL REFERENCES role (id) ON DELETE CASCADE,
    permission_id VARCHAR(100) NOT NULL,
    PRIMARY KEY (role_id, permission_id)
);

-- Human-readable restrictions shown in the UI's permission preview.
CREATE TABLE role_restriction (
    role_id  VARCHAR(50)  NOT NULL REFERENCES role (id) ON DELETE CASCADE,
    position INT          NOT NULL,
    text     VARCHAR(200) NOT NULL,
    PRIMARY KEY (role_id, position)
);

-- Audit events waiting to be delivered to audit-service (see service-common AuditOutbox).
CREATE TABLE outbox_event (
    id          VARCHAR(36)  PRIMARY KEY,
    type        VARCHAR(40)  NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    actor       VARCHAR(200) NOT NULL,
    message     TEXT         NOT NULL,
    sent_at     TIMESTAMPTZ
);
CREATE INDEX ix_outbox_event_pending ON outbox_event (occurred_at) WHERE sent_at IS NULL;
