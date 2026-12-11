package nibby.finance

import org.jetbrains.exposed.sql.Table

internal object Settlements : Table("settlement_allocations") {
    val id = uuid("id")
    val group = uuid("group_id")
    val charge = uuid("charge_id")
    val operation = uuid("debt_operation_id")
    val amount = long("amount_minor")
    val position = integer("position")
    override val primaryKey = PrimaryKey(id)
}

internal object Offsets : Table("offset_allocations") {
    val id = uuid("id")
    val group = uuid("group_id")
    val first = uuid("first_charge_id")
    val second = uuid("second_charge_id")
    val amount = long("amount_minor")
    val sequence = long("sequence")
    override val primaryKey = PrimaryKey(id)
}
