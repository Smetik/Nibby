-- При DELETE группы каскады из разных ветвей должны успеть удалить зависимые строки.
-- В обычных командах эти ограничения по-прежнему проверяются после каждого SQL-оператора.
DO $$
DECLARE
    fk record;
BEGIN
    FOR fk IN
        SELECT conrelid::regclass AS relation, conname
        FROM pg_constraint
        WHERE contype = 'f' AND confdeltype = 'a' AND NOT condeferrable
          AND conrelid IN (
            'history_events'::regclass, 'purchase_lots'::regclass, 'lot_periods'::regclass,
            'split_participants'::regclass, 'stock_operations'::regclass, 'valuation_slices'::regclass,
            'stock_cost_allocations'::regclass, 'charges'::regclass, 'debt_operations'::regclass,
            'settlement_allocations'::regclass, 'offset_allocations'::regclass,
            'buyout_requests'::regclass, 'buyout_split_participants'::regclass
          )
    LOOP
        EXECUTE format('ALTER TABLE %s ALTER CONSTRAINT %I DEFERRABLE INITIALLY IMMEDIATE', fk.relation, fk.conname);
    END LOOP;
END $$;
