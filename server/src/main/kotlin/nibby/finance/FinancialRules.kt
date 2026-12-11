package nibby.finance

import nibby.core.fail
import java.math.BigInteger
import java.util.UUID

internal data class Due(val id: UUID, val amount: Long)

internal data class Match(val first: UUID, val second: UUID, val amount: Long)

internal object FinancialRules {
    fun minor(value: BigInteger): Long = try {
        value.longValueExact()
    } catch (_: ArithmeticException) {
        fail(422, "INTEGER_OVERFLOW", "Сумма превышает допустимый диапазон.")
    }

    fun settle(amount: Long, charges: List<Due>): List<Due> {
        require(amount > 0)
        var remaining = amount
        val parts = mutableListOf<Due>()
        for (charge in charges) {
            if (remaining == 0L) break
            val used = minOf(remaining, charge.amount)
            if (used > 0) parts += Due(charge.id, used)
            remaining -= used
        }
        check(remaining == 0L) { "Остатки начислений расходятся с долгом пары" }
        return parts
    }

    // зачитываем встречные долги от старых начислений к новым
    fun offsets(forward: List<Due>, reverse: List<Due>): List<Match> {
        val matches = mutableListOf<Match>()
        var i = 0
        var j = 0
        var usedForward = 0L
        var usedReverse = 0L
        while (i < forward.size && j < reverse.size) {
            val left = forward[i]
            val right = reverse[j]
            val amount = minOf(left.amount - usedForward, right.amount - usedReverse)
            check(amount > 0)
            matches += Match(left.id, right.id, amount)
            usedForward += amount
            usedReverse += amount
            if (usedForward == left.amount) {
                i++
                usedForward = 0
            }
            if (usedReverse == right.amount) {
                j++
                usedReverse = 0
            }
        }
        return matches
    }

    fun initialState(kind: String, actor: UUID, debtor: UUID, creditor: UUID): String {
        if (kind !in setOf("REPAYMENT", "FORGIVENESS") || debtor == creditor)
            fail(422, "VALIDATION_ERROR", "Проверьте вид операции и участников.")
        if (actor == debtor) return "PENDING"
        if (actor != creditor || kind != "FORGIVENESS")
            fail(403, "FORBIDDEN", "Нет прав на создание этой операции.")
        return "CONFIRMED"
    }

    fun decision(kind: String, confirm: Boolean, requested: Long, current: Long): String = when {
        !confirm -> "REJECTED"
        requested <= current -> "CONFIRMED"
        kind == "REPAYMENT" -> "REJECTED"
        else -> "STALE"
    }
}
