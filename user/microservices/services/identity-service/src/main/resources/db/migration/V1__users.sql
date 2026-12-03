-- User accounts. Password hashes use Spring Security's {bcrypt}$2a$12$... format and never leave this service.
CREATE TABLE app_user (
    id                  VARCHAR(36)  PRIMARY KEY,
    username            VARCHAR(32)  NOT NULL,
    first_name          VARCHAR(50)  NOT NULL,
    last_name           VARCHAR(50)  NOT NULL,
    email               VARCHAR(254) NOT NULL,
    employee_id         VARCHAR(20)  NOT NULL,
    department          VARCHAR(100) NOT NULL,
    role_id             VARCHAR(50)  NOT NULL,   -- owned by access-service; validated on write
    status              VARCHAR(10)  NOT NULL CHECK (status IN ('Active', 'Inactive')),
    created_at          TIMESTAMPTZ  NOT NULL,
    online              BOOLEAN      NOT NULL DEFAULT FALSE,
    all_clients         BOOLEAN      NOT NULL DEFAULT FALSE,
    password_hash       VARCHAR(100),
    password_changed_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_app_user_username    ON app_user (lower(username));
CREATE UNIQUE INDEX ux_app_user_email       ON app_user (lower(email));
CREATE UNIQUE INDEX ux_app_user_employee_id ON app_user (upper(employee_id));

-- RCM Charge client codes a user may access when all_clients is false.
CREATE TABLE user_client (
    user_id     VARCHAR(36) NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    client_code VARCHAR(20) NOT NULL,
    PRIMARY KEY (user_id, client_code)
);

-- Failed sign-ins per attempted username (real or not), shared by every instance of this service.
CREATE TABLE login_throttle (
    username     VARCHAR(64) PRIMARY KEY,
    failures     INT         NOT NULL,
    locked_until TIMESTAMPTZ,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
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
