ALTER TABLE auth_sessions
    ADD CONSTRAINT auth_session_lifetime CHECK (refresh_expires_at > created_at);

ALTER TABLE password_reset_tokens
    ADD CONSTRAINT reset_token_lifetime CHECK (expires_at > created_at);

ALTER TABLE lot_periods
    ADD CONSTRAINT lot_period_chronology CHECK (closed_at IS NULL OR closed_at >= opened_at);

ALTER TABLE settlement_allocations ADD UNIQUE (group_id, id);
ALTER TABLE offset_allocations ADD UNIQUE (group_id, id);
