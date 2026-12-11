CREATE TABLE charges (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    period_id uuid NOT NULL,
    stock_operation_id uuid,
    debtor_membership_id uuid NOT NULL,
    creditor_membership_id uuid NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    sequence bigint NOT NULL CHECK (sequence >= 1),
    voided_by_event_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (group_id, id),
    UNIQUE (group_id, sequence),
    CHECK (debtor_membership_id <> creditor_membership_id),
    FOREIGN KEY (group_id, period_id) REFERENCES lot_periods(group_id, id) ON DELETE CASCADE,
    FOREIGN KEY (group_id, stock_operation_id) REFERENCES stock_operations(group_id, id),
    FOREIGN KEY (group_id, debtor_membership_id) REFERENCES memberships(group_id, id),
    FOREIGN KEY (group_id, creditor_membership_id) REFERENCES memberships(group_id, id),
    FOREIGN KEY (group_id, voided_by_event_id) REFERENCES history_events(group_id, id)
        DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX charges_pair ON charges(group_id, debtor_membership_id, creditor_membership_id, sequence);
CREATE INDEX charges_period ON charges(group_id, period_id);
CREATE INDEX charges_consumption ON charges(group_id, stock_operation_id);

CREATE TABLE debt_operations (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL REFERENCES households(id) ON DELETE CASCADE,
    kind varchar(12) NOT NULL CHECK (kind IN ('REPAYMENT','FORGIVENESS')),
    debtor_membership_id uuid NOT NULL,
    creditor_membership_id uuid NOT NULL,
    initiator_membership_id uuid NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    state varchar(10) NOT NULL CHECK (state IN ('PENDING','CONFIRMED','REJECTED','STALE','CANCELLED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at timestamptz NOT NULL DEFAULT now(),
    resolved_at timestamptz,
    UNIQUE (group_id, id),
    CHECK (debtor_membership_id <> creditor_membership_id),
    CHECK (initiator_membership_id IN (debtor_membership_id, creditor_membership_id)),
    CHECK (kind <> 'REPAYMENT' OR (initiator_membership_id = debtor_membership_id AND state <> 'STALE')),
    CHECK ((state = 'PENDING') = (resolved_at IS NULL)),
    CHECK (resolved_at IS NULL OR resolved_at >= created_at),
    FOREIGN KEY (group_id, debtor_membership_id) REFERENCES memberships(group_id, id),
    FOREIGN KEY (group_id, creditor_membership_id) REFERENCES memberships(group_id, id)
);
CREATE INDEX debt_operations_list ON debt_operations(group_id, created_at, id);
CREATE INDEX debt_operations_state ON debt_operations(group_id, kind, state, created_at, id);

CREATE TABLE settlement_allocations (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    charge_id uuid NOT NULL,
    debt_operation_id uuid NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    position integer NOT NULL CHECK (position >= 0),
    UNIQUE (group_id, charge_id, debt_operation_id),
    UNIQUE (group_id, debt_operation_id, position),
    FOREIGN KEY (group_id, charge_id) REFERENCES charges(group_id, id) ON DELETE CASCADE,
    FOREIGN KEY (group_id, debt_operation_id) REFERENCES debt_operations(group_id, id)
);

CREATE TABLE offset_allocations (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    first_charge_id uuid NOT NULL,
    second_charge_id uuid NOT NULL,
    amount_minor bigint NOT NULL CHECK (amount_minor > 0),
    sequence bigint NOT NULL CHECK (sequence >= 1),
    reversed_by_event_id uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (group_id, sequence),
    CHECK (first_charge_id < second_charge_id),
    FOREIGN KEY (group_id, first_charge_id) REFERENCES charges(group_id, id) ON DELETE CASCADE,
    FOREIGN KEY (group_id, second_charge_id) REFERENCES charges(group_id, id),
    FOREIGN KEY (group_id, reversed_by_event_id) REFERENCES history_events(group_id, id)
        DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX offsets_first ON offset_allocations(group_id, first_charge_id);
CREATE INDEX offsets_second ON offset_allocations(group_id, second_charge_id);

-- Все денежные связи неизменны. Остаток начисления считается в одном месте, в том числе
-- для встречного начисления при отмене зачёта. numeric в агрегатах исключает переполнение.
CREATE VIEW charge_balances WITH (security_invoker = true) AS
SELECT c.*, debtor.user_id AS debtor_user_id, creditor.user_id AS creditor_user_id,
       settled.amount::bigint AS settled_minor, netted.amount::bigint AS offset_minor,
       CASE WHEN c.voided_by_event_id IS NULL THEN c.amount_minor - settled.amount - netted.amount
            ELSE 0 END AS outstanding_minor
FROM charges c
JOIN memberships debtor ON (debtor.group_id, debtor.id) = (c.group_id, c.debtor_membership_id)
JOIN memberships creditor ON (creditor.group_id, creditor.id) = (c.group_id, c.creditor_membership_id)
CROSS JOIN LATERAL (
    SELECT coalesce(sum(a.amount_minor), 0) AS amount FROM settlement_allocations a
    WHERE a.group_id = c.group_id AND a.charge_id = c.id
) settled
CROSS JOIN LATERAL (
    SELECT coalesce(sum(a.amount_minor), 0) AS amount FROM offset_allocations a
    WHERE a.group_id = c.group_id AND a.reversed_by_event_id IS NULL
      AND c.id IN (a.first_charge_id, a.second_charge_id)
) netted;

CREATE VIEW pair_balances WITH (security_invoker = true) AS
SELECT group_id,
       least(debtor_user_id, creditor_user_id) AS first_user_id,
       greatest(debtor_user_id, creditor_user_id) AS second_user_id,
       sum(CASE WHEN debtor_user_id < creditor_user_id THEN outstanding_minor
                ELSE -outstanding_minor END) AS net_minor
FROM charge_balances
WHERE outstanding_minor > 0
GROUP BY group_id, least(debtor_user_id, creditor_user_id), greatest(debtor_user_id, creditor_user_id);

CREATE VIEW operation_parties WITH (security_invoker = true) AS
SELECT op.*, debtor.user_id AS debtor_user_id, creditor.user_id AS creditor_user_id,
       CASE WHEN op.initiator_membership_id = debtor.id THEN debtor.user_id ELSE creditor.user_id END AS initiator_user_id
FROM debt_operations op
JOIN memberships debtor ON (debtor.group_id, debtor.id) = (op.group_id, op.debtor_membership_id)
JOIN memberships creditor ON (creditor.group_id, creditor.id) = (op.group_id, op.creditor_membership_id);
