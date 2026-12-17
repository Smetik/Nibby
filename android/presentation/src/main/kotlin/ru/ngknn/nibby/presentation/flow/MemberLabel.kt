package ru.ngknn.nibby.presentation.flow

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.presentation.R
import java.util.Locale

/** Подписывает текущего пользователя и участников из доступного состава группы */
@Composable
internal fun memberLabel(
    id: UserId,
    me: UserId?,
    members: List<Membership>,
): String =
    if (id ==
        me
    ) {
        stringResource(R.string.person_you)
    } else {
        members.find { it.userId == id }?.let { member ->
            val number = duplicateMemberNumber(id, me, members)
            if (number == null) member.displayName else stringResource(R.string.group_member_number, member.displayName, number)
        } ?: stringResource(R.string.group_member)
    }

/** Нумерует одноименных участников по стабильному порядку без показа идентификаторов */
internal fun duplicateMemberNumber(
    id: UserId,
    me: UserId?,
    members: List<Membership>,
): Int? {
    fun Membership.nameKey() = displayName.trim().lowercase(Locale.ROOT)
    val name = members.find { it.userId == id }?.nameKey() ?: return null
    val duplicates = members.filter { it.userId != me && it.nameKey() == name }.sortedBy { it.userId.value }
    return if (duplicates.size < 2) null else duplicates.indexOfFirst { it.userId == id }.takeIf { it >= 0 }?.plus(1)
}
