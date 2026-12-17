package ru.ngknn.nibby.presentation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.presentation.flow.allPages
import java.time.Instant

class PageReadsTest {
    @Test
    fun loadsAllPagesAndRetainsOfflineMarker() =
        runTest {
            val pages =
                listOf(
                    ReadState.Data(ReadSnapshot(Page.create(listOf("A"), 1, Instant.EPOCH), Instant.EPOCH), Freshness.CURRENT),
                    ReadState.Data(
                        ReadSnapshot(Page.create(listOf("B"), null, Instant.EPOCH), Instant.EPOCH),
                        Freshness.STALE,
                        StaleReason.OFFLINE,
                    ),
                )
            val combined = allPages { request -> flowOf(pages[request.offset]) }.first() as ReadState.Data
            assertEquals(listOf("A", "B"), combined.snapshot.value)
            assertEquals(StaleReason.OFFLINE, combined.staleReason)
        }

    @Test
    fun failureOnLaterPageDoesNotExposePartialMembershipList() =
        runTest {
            val result =
                allPages { request ->
                    if (request.offset == 0) {
                        flowOf(
                            ReadState.Data(
                                ReadSnapshot(Page.create(listOf("A"), 1, Instant.EPOCH), Instant.EPOCH),
                                Freshness.CURRENT,
                            ),
                        )
                    } else {
                        flowOf(ReadState.Unavailable(DomainError.Timeout))
                    }
                }.first()
            assertEquals(ReadState.Unavailable(DomainError.Timeout), result)
        }
}
