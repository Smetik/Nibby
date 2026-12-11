-- Служебные households/memberships доступны для поиска членства и приглашений.
-- Для предметных таблиц приложение задаёт группу только внутри проверенной транзакции.
DO $$
DECLARE
    table_name text;
BEGIN
    FOREACH table_name IN ARRAY ARRAY[
        'history_events', 'purchase_lots', 'lot_periods', 'split_participants',
        'stock_operations', 'valuation_slices', 'stock_cost_allocations', 'charges',
        'debt_operations', 'settlement_allocations', 'offset_allocations',
        'buyout_requests', 'buyout_split_participants'
    ] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', table_name);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', table_name);
        EXECUTE format($policy$CREATE POLICY group_scope ON %I
            USING (group_id = nullif(current_setting('nibby.group_id', true), '')::uuid)
            WITH CHECK (group_id = nullif(current_setting('nibby.group_id', true), '')::uuid)$policy$, table_name);
    END LOOP;
END $$;
