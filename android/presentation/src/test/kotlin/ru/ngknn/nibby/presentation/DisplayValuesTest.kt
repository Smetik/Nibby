package ru.ngknn.nibby.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.presentation.flow.displayAmount
import ru.ngknn.nibby.presentation.flow.duplicateMemberNumber
import ru.ngknn.nibby.presentation.flow.userDate
import ru.ngknn.nibby.presentation.inventory.productPicture
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

class DisplayValuesTest {
    @Test
    fun formatsKopecksWithRussianSeparatorsWithoutRounding() {
        val russian = Locale.forLanguageTag("ru-RU")
        assertEquals("60,00 ₽", MoneyMinor(6000).displayAmount(russian))
        assertEquals("300,00 ₽", MoneyMinor(30000).displayAmount(russian))
        assertEquals("1 250,50 ₽", MoneyMinor(125050).displayAmount(russian))
        assertEquals("1,250.50 ₽", MoneyMinor(125050).displayAmount(Locale.US))
    }

    @Test
    fun usesLocalDayForEventsAcrossMidnight() {
        val event = Instant.parse("2026-12-16T22:05:00Z")
        assertEquals(LocalDate.of(2026, 12, 17), event.userDate(ZoneId.of("Europe/Moscow")))
        assertEquals(LocalDate.of(2026, 12, 16), event.userDate(ZoneId.of("America/New_York")))
        val anotherEvent = Instant.parse("2026-12-17T01:05:00Z")
        assertEquals(LocalDate.of(2026, 12, 16), anotherEvent.userDate(ZoneId.of("America/New_York")))
        assertEquals(LocalDate.of(2026, 12, 17), anotherEvent.userDate(ZoneId.of("Asia/Tokyo")))
    }

    @Test
    fun numbersNamesakesByIdAndSkipsCurrentUser() {
        val me = member(1, "Анна")
        val first = member(2, "Анна")
        val second = member(3, "анна")
        val other = member(4, "Борис")
        val members = listOf(second, me, other, first)
        assertEquals(1, duplicateMemberNumber(first.userId, me.userId, members))
        assertEquals(2, duplicateMemberNumber(second.userId, me.userId, members.reversed()))
        assertNull(duplicateMemberNumber(me.userId, me.userId, members))
        assertNull(duplicateMemberNumber(other.userId, me.userId, members))
    }

    @Test
    fun usesWholeProductWordsInRussianAndEnglish() {
        assertEquals(R.drawable.nibby_product_milk, productPicture("  МОЛОКО 3,2%"))
        assertEquals(R.drawable.nibby_product_eggs, productPicture("Eggs XL"))
        assertEquals(R.drawable.nibby_product_yogurt, productPicture("Yoghurt"))
        assertEquals(R.drawable.nibby_ic_package, productPicture("milkshake"))
        assertEquals(R.drawable.nibby_ic_package, productPicture("сырок"))
    }

    private fun member(
        id: Long,
        name: String,
    ) = Membership.create(
        MembershipId(UUID(0, id)),
        firstGroup.id,
        UserId(UUID(0, id)),
        name,
        GroupRole.MEMBER,
        MembershipState.ACTIVE,
        Instant.EPOCH,
        null,
    )
}
