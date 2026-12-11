CREATE TABLE households (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name varchar(100) NOT NULL CHECK (length(trim(name)) > 0),
    currency_code char(3) NOT NULL DEFAULT 'RUB' CHECK (currency_code ~ '^[A-Z]{3}$'),
    invitation_code varchar(32) NOT NULL UNIQUE CHECK (length(invitation_code) >= 16),
    next_sequence bigint NOT NULL DEFAULT 1 CHECK (next_sequence >= 1),
    next_queue_order bigint NOT NULL DEFAULT 1 CHECK (next_queue_order >= 1),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE memberships (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id uuid NOT NULL REFERENCES households(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES users(id),
    role varchar(10) NOT NULL CHECK (role IN ('MEMBER', 'ADMIN')),
    state varchar(10) NOT NULL DEFAULT 'ACTIVE' CHECK (state IN ('ACTIVE', 'LEFT', 'EXCLUDED')),
    queue_order bigint NOT NULL CHECK (queue_order >= 1),
    joined_at timestamptz NOT NULL DEFAULT now(),
    ended_at timestamptz,
    UNIQUE (group_id, id),
    UNIQUE (group_id, queue_order),
    CHECK ((state = 'ACTIVE') = (ended_at IS NULL)),
    CHECK (ended_at IS NULL OR ended_at >= joined_at)
);
CREATE UNIQUE INDEX memberships_active_user ON memberships (group_id, user_id) WHERE state = 'ACTIVE';
CREATE UNIQUE INDEX memberships_active_admin ON memberships (group_id) WHERE role = 'ADMIN' AND state = 'ACTIVE';
CREATE INDEX memberships_user_state ON memberships (user_id, state, joined_at, id);

CREATE TABLE history_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id uuid NOT NULL REFERENCES households(id) ON DELETE CASCADE,
    actor_membership_id uuid NOT NULL,
    kind varchar(40) NOT NULL,
    sequence bigint NOT NULL CHECK (sequence >= 1),
    resource_type varchar(40) NOT NULL,
    resource_id uuid NOT NULL,
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (group_id, id),
    UNIQUE (group_id, sequence),
    FOREIGN KEY (group_id, actor_membership_id) REFERENCES memberships(group_id, id)
);
CREATE INDEX history_events_resource ON history_events (group_id, resource_type, resource_id);

CREATE TABLE idempotency_records (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    group_id uuid REFERENCES households(id) ON DELETE CASCADE,
    operation varchar(100) NOT NULL,
    key uuid NOT NULL,
    request_hash bytea NOT NULL,
    http_status integer CHECK (http_status BETWEEN 200 AND 599),
    response_body jsonb,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (actor_user_id, operation, key)
);
CREATE INDEX idempotency_records_group ON idempotency_records(group_id);
CREATE INDEX idempotency_records_actor_time ON idempotency_records(actor_user_id, created_at);
