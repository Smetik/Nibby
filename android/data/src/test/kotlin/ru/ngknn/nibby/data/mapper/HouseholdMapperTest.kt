package ru.ngknn.nibby.data.mapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.remote.dto.ExitConditionsDto
import ru.ngknn.nibby.data.remote.dto.GroupDto
import ru.ngknn.nibby.data.remote.dto.MembershipDto
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.MembershipState

/** Проверяет статус членства, роль и серверные условия выхода */
internal class HouseholdMapperTest {
    @Test
    fun rejectsUnknownRoleAndPreservesFormerMembership() {
        val group = GroupDto(GROUP, "Дом", "RUB", "ADMIN", TIME).toDomain()
        assertEquals(GroupRole.ADMIN, group.myRole)
        assertThrows(IllegalArgumentException::class.java) {
            GroupDto(GROUP, "Дом", "RUB", "UNKNOWN", TIME).toDomain()
        }

        val membership = MembershipDto(MEMBER, GROUP, MEMBER, "Анна", "MEMBER", "LEFT", TIME, TIME).toDomain()
        assertEquals(MembershipState.LEFT, membership.state)
        assertEquals(group.id, membership.groupId)
    }

    @Test
    fun mapsPendingRequestsWithoutChangingServerExitDecision() {
        val conditions = ExitConditionsDto(true, emptyList(), emptyList(), false, 3).toDomain()
        assertTrue(conditions.canLeave)
        assertEquals(3L, conditions.pendingRequests)
    }

    private companion object {
        const val GROUP = "00000000-0000-0000-0000-000000000001"
        const val MEMBER = "00000000-0000-0000-0000-000000000002"
        const val TIME = "2026-12-15T12:00:00Z"
    }
}
