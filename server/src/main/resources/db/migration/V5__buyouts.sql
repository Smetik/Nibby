CREATE TABLE buyout_requests (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id uuid NOT NULL,
    source_period_id uuid NOT NULL,
    buyer_membership_id uuid NOT NULL,
    agreed_quantity bigint NOT NULL CHECK (agreed_quantity > 0),
    price_minor bigint NOT NULL CHECK (price_minor >= 0),
    new_mode varchar(16) NOT NULL CHECK (new_mode IN ('PERSONAL','EQUAL','BY_CONSUMPTION')),
    state varchar(18) NOT NULL DEFAULT 'PROPOSED' CHECK (state IN
        ('PROPOSED','ACCEPTED','PAYMENT_MARKED','PAYMENT_REJECTED','COMPLETED','REJECTED','STALE','CANCELLED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    CHECK (updated_at >= created_at),
    UNIQUE (group_id,id),
    FOREIGN KEY (group_id,source_period_id) REFERENCES lot_periods(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,buyer_membership_id) REFERENCES memberships(group_id,id)
);
CREATE INDEX buyout_requests_source ON buyout_requests (group_id,source_period_id,state);
CREATE INDEX buyout_requests_list ON buyout_requests (group_id,created_at,id);

CREATE TABLE buyout_split_participants (
    group_id uuid NOT NULL,
    request_id uuid NOT NULL,
    membership_id uuid NOT NULL,
    PRIMARY KEY (group_id,request_id,membership_id),
    FOREIGN KEY (group_id,request_id) REFERENCES buyout_requests(group_id,id) ON DELETE CASCADE,
    FOREIGN KEY (group_id,membership_id) REFERENCES memberships(group_id,id)
);
ALTER TABLE stock_operations ADD FOREIGN KEY (group_id,buyout_request_id)
    REFERENCES buyout_requests(group_id,id);
