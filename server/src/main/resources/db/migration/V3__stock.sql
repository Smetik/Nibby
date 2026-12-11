CREATE TABLE purchase_lots (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL REFERENCES households(id) ON DELETE CASCADE,
    product_name varchar(160) NOT NULL CHECK (length(trim(product_name)) > 0),
    unit varchar(3) NOT NULL CHECK (unit IN ('G', 'ML', 'PCS')),
    barcode varchar(32) CHECK (barcode ~ '^[0-9]{8,14}$'),
    payer_membership_id uuid NOT NULL,
    author_membership_id uuid NOT NULL,
    initial_quantity bigint NOT NULL CHECK (initial_quantity > 0),
    initial_cost_minor bigint NOT NULL CHECK (initial_cost_minor >= 0),
    purchase_date date NOT NULL,
    state varchar(10) NOT NULL CHECK (state IN ('ACTIVE', 'DELETED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (group_id,id),
    FOREIGN KEY (group_id,payer_membership_id) REFERENCES memberships(group_id,id),
    FOREIGN KEY (group_id,author_membership_id) REFERENCES memberships(group_id,id)
);
CREATE INDEX purchase_lot_list ON purchase_lots(group_id,state,created_at,id);

CREATE TABLE lot_periods (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    lot_id uuid NOT NULL,
    owner_membership_id uuid,
    mode varchar(16) CHECK (mode IN ('PERSONAL', 'EQUAL', 'BY_CONSUMPTION')),
    base_quantity bigint NOT NULL CHECK (base_quantity > 0),
    base_cost_minor bigint NOT NULL CHECK (base_cost_minor >= 0),
    remaining_quantity bigint NOT NULL CHECK (remaining_quantity BETWEEN 0 AND base_quantity),
    state varchar(8) NOT NULL CHECK (state IN ('ACTIVE','VOID','CLOSED')),
    opened_at timestamptz NOT NULL DEFAULT now(),
    closed_at timestamptz,
    UNIQUE (group_id,id),
    CHECK ((owner_membership_id IS NULL AND mode IS NULL AND base_cost_minor = 0)
        OR (owner_membership_id IS NOT NULL AND mode IS NOT NULL)),
    CHECK ((state = 'ACTIVE' AND closed_at IS NULL)
        OR (state <> 'ACTIVE' AND closed_at IS NOT NULL AND remaining_quantity = 0)),
    FOREIGN KEY (group_id,lot_id) REFERENCES purchase_lots(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,owner_membership_id) REFERENCES memberships(group_id,id)
);
CREATE UNIQUE INDEX one_active_period ON lot_periods(group_id,lot_id) WHERE state='ACTIVE';
CREATE INDEX lot_period_owner ON lot_periods(group_id,owner_membership_id,state);

CREATE TABLE split_participants (
    group_id uuid NOT NULL,
    period_id uuid NOT NULL,
    membership_id uuid NOT NULL,
    share_minor bigint NOT NULL CHECK (share_minor >= 0),
    rounding_order integer NOT NULL CHECK (rounding_order >= 0),
    PRIMARY KEY (group_id,period_id,membership_id),
    UNIQUE (group_id,period_id,rounding_order),
    FOREIGN KEY (group_id,period_id) REFERENCES lot_periods(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,membership_id) REFERENCES memberships(group_id,id)
);

CREATE TABLE stock_operations (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    period_id uuid NOT NULL,
    kind varchar(16) NOT NULL CHECK (kind IN ('CONSUME','CANCEL','DISCARD','TAKE','GIVE_TO_GROUP','BUYOUT')),
    author_membership_id uuid NOT NULL,
    quantity bigint NOT NULL CHECK (quantity > 0),
    cost_minor bigint NOT NULL CHECK (cost_minor >= 0),
    reason varchar(500),
    cancel_of_id uuid,
    target_period_id uuid,
    buyout_request_id uuid,
    sequence bigint NOT NULL CHECK (sequence > 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (group_id,id),
    UNIQUE (group_id,sequence),
    UNIQUE (group_id,cancel_of_id),
    UNIQUE (group_id,target_period_id),
    UNIQUE (group_id,buyout_request_id),
    CHECK ((kind = 'CANCEL') = (cancel_of_id IS NOT NULL)),
    CHECK (kind <> 'CANCEL' OR (reason IS NOT NULL AND length(trim(reason)) > 0)),
    CHECK ((kind IN ('GIVE_TO_GROUP','BUYOUT')) = (target_period_id IS NOT NULL)),
    CHECK ((kind = 'BUYOUT') = (buyout_request_id IS NOT NULL)),
    CHECK (period_id <> target_period_id AND id <> cancel_of_id),
    FOREIGN KEY (group_id,period_id) REFERENCES lot_periods(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,author_membership_id) REFERENCES memberships(group_id,id),
    FOREIGN KEY (group_id,cancel_of_id) REFERENCES stock_operations(group_id,id),
    FOREIGN KEY (group_id,target_period_id) REFERENCES lot_periods(group_id,id)
);
CREATE UNIQUE INDEX one_outgoing_transfer ON stock_operations(group_id,period_id)
    WHERE kind IN ('GIVE_TO_GROUP','BUYOUT');
CREATE INDEX stock_operations_period ON stock_operations(group_id,period_id,sequence);

CREATE TABLE valuation_slices (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    period_id uuid NOT NULL,
    base_quantity bigint NOT NULL CHECK (base_quantity > 0),
    base_cost_minor bigint NOT NULL CHECK (base_cost_minor >= 0),
    used_quantity bigint NOT NULL DEFAULT 0 CHECK (used_quantity BETWEEN 0 AND base_quantity),
    used_cost_minor bigint NOT NULL DEFAULT 0 CHECK (used_cost_minor BETWEEN 0 AND base_cost_minor),
    restored_from_allocation_id uuid,
    sequence bigint NOT NULL CHECK (sequence >= 1),
    retired_by_event_id uuid,
    UNIQUE (group_id,id),
    UNIQUE (group_id,sequence),
    UNIQUE (group_id,restored_from_allocation_id),
    FOREIGN KEY (group_id,period_id) REFERENCES lot_periods(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,retired_by_event_id) REFERENCES history_events(group_id,id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX valuation_slices_period ON valuation_slices(group_id,period_id,sequence);

CREATE TABLE stock_cost_allocations (
    id uuid PRIMARY KEY,
    group_id uuid NOT NULL,
    operation_id uuid NOT NULL,
    slice_id uuid NOT NULL,
    quantity bigint NOT NULL CHECK (quantity > 0),
    cost_minor bigint NOT NULL CHECK (cost_minor >= 0),
    position integer NOT NULL CHECK (position >= 0),
    UNIQUE (group_id,id),
    UNIQUE (group_id,operation_id,slice_id),
    UNIQUE (group_id,operation_id,position),
    FOREIGN KEY (group_id,operation_id) REFERENCES stock_operations(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,slice_id) REFERENCES valuation_slices(group_id,id)
);
ALTER TABLE valuation_slices ADD FOREIGN KEY (group_id,restored_from_allocation_id)
    REFERENCES stock_cost_allocations(group_id,id);
