package nibby

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.*
import nibby.auth.ResetMail
import nibby.catalog.Catalog
import nibby.catalog.ProductNames
import nibby.core.fail
import nibby.core.Store
import nibby.core.obj
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import kotlin.test.*
import nibby.core.migrateDatabase


class ServerIntegrationTest {
    private val secret = "local-integration-secret-with-more-than-32-bytes"
    private val password = "test-password-2026!"

    private fun integration(block: suspend ApplicationTestBuilder.(Store, LinkedBlockingQueue<String>) -> Unit) {
        val url = System.getenv("TEST_DATABASE_URL")
        assumeTrue(url != null, "TEST_DATABASE_URL требуется для тестов PostgreSQL")

        val databaseUrl = requireNotNull(url)
        val user = System.getenv("TEST_DATABASE_USER") ?: "nibby"
        val password = System.getenv("TEST_DATABASE_PASSWORD") ?: ""

        Store(databaseUrl, user, password).use { store ->
            migrateDatabase(databaseUrl, user, password)
            val mail = LinkedBlockingQueue<String>()

            testApplication {
                application {
                    val catalog = Catalog(ProductNames { barcode ->
                        when (barcode) {
                            "12345678" -> "Йогурт"
                            "12345679" -> null
                            "12345680" -> fail(503, "UPSTREAM_UNAVAILABLE", "Каталог недоступен.")
                            else -> fail(504, "UPSTREAM_TIMEOUT", "Каталог не ответил вовремя.")
                        }
                    })
                    nibbyModule(store, secret, ResetMail { _, token -> mail.add(token) }, catalog)
                }
                block(store, mail)
            }
        }
    }

    private data class User(val id: String, val access: String, val refresh: String, val email: String)

    private suspend fun ApplicationTestBuilder.call(
        method: HttpMethod, route: String, user: User? = null, body: JsonObject? = null, key: UUID = UUID.randomUUID()
    ): HttpResponse = client.request("/api/v1/$route") {
        this.method = method
        header("Idempotency-Key", key)
        if (user != null) bearerAuth(user.access)
        if (body != null) {
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
    }

    private suspend fun HttpResponse.json(expected: Int): JsonObject {
        val text = bodyAsText()
        assertEquals(expected, status.value, text)
        return Json.parseToJsonElement(text).jsonObject
    }

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
    private fun JsonObject.child(name: String) = getValue(name).jsonObject

    private suspend fun ApplicationTestBuilder.register(): User {
        val email = "${UUID.randomUUID()}@example.org"
        val body = call(HttpMethod.Post, "auth/register", body = obj("email" to email,
            "displayName" to "Анна", "password" to password)).json(201)
        return User(body.child("user").text("id"), body.text("accessToken"), body.text("refreshToken"), email)
    }

    private suspend fun ApplicationTestBuilder.group(user: User) =
        call(HttpMethod.Post, "groups", user, obj("name" to "Комната 31")).json(201).text("id")

    private suspend fun ApplicationTestBuilder.join(group: String, owner: User, member: User) {
        val code = call(HttpMethod.Get, "groups/$group", owner).json(200).text("invitationCode")
        call(HttpMethod.Post, "groups/join", member, obj("code" to code)).json(201)
    }

    private suspend fun ApplicationTestBuilder.purchase(group: String, owner: User, quantity: Int, mode: String) =
        call(HttpMethod.Post, "groups/$group/purchases", owner, obj("name" to "Йогурт", "unit" to "PCS",
            "quantity" to quantity, "totalCostMinor" to 100, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to mode)).json(201)

    private suspend fun <T> together(first: suspend () -> T, second: suspend () -> T): List<T> = coroutineScope {
        val start = CompletableDeferred<Unit>()
        val jobs = listOf(first, second).map { request ->
            async(start = CoroutineStart.UNDISPATCHED) {
                start.await()
                request()
            }
        }
        start.complete(Unit)
        jobs.awaitAll()
    }

    @Test
    fun cancellationCannotRestoreStockToExcludedOwner() = integration { _, _ ->
        val author = register()
        val former = register()
        val group = group(author)
        join(group, author, former)
        val prefix = "groups/$group"
        val lot = call(HttpMethod.Post, "$prefix/purchases", former, obj("name" to "Йогурт", "unit" to "PCS",
            "quantity" to 1, "totalCostMinor" to 100, "purchaseDate" to "2026-11-30",
            "payerUserId" to former.id, "mode" to "EQUAL", "participantUserIds" to listOf(former.id))).json(201)
        val path = "$prefix/purchases/${lot.text("id")}"
        val movement = call(HttpMethod.Post, "$path/consumptions", author,
            obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)).json(201).child("consumption")
        assertEquals(204, call(HttpMethod.Delete, "$prefix/members/${former.id}", author).status.value)
        val before = call(HttpMethod.Get, path, author).json(200)
        val historyBefore = call(HttpMethod.Get, "$prefix/history", author).json(200)
        val error = call(HttpMethod.Post, "$prefix/consumptions/${movement.text("id")}/cancellation",
            author, obj("reason" to "Ошибка")).json(409)
        assertEquals("FORMER_MEMBER_RESTORATION", error.text("code"))
        assertEquals(before, call(HttpMethod.Get, path, author).json(200))
        assertEquals(historyBefore["items"], call(HttpMethod.Get, "$prefix/history", author).json(200)["items"])
    }

    @Test
    fun deleteAndFinancialEditCannotReopenDebtAfterMemberLeaves() = integration { store, _ ->
        val owner = register()
        val former = register()
        val group = group(owner)
        join(group, owner, former)
        val prefix = "groups/$group"
        val first = call(HttpMethod.Post, "$prefix/purchases", owner, obj("name" to "Молоко", "unit" to "PCS",
            "quantity" to 1, "totalCostMinor" to 100, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to "EQUAL", "participantUserIds" to listOf(former.id))).json(201)
        val second = purchase(group, former, 1, "BY_CONSUMPTION")
        call(HttpMethod.Post, "$prefix/purchases/${second.text("id")}/consumptions", owner,
            obj("periodId" to second.child("currentPeriod").text("id"), "quantity" to 1)).json(201)
        assertEquals(204, call(HttpMethod.Post, "$prefix/leave", former).status.value)
        val path = "$prefix/purchases/${first.text("id")}"
        val debts = "$prefix/debts/${former.id}"
        val history = "$prefix/history"
        val debtBefore = call(HttpMethod.Get, debts, owner).json(200)
        assertEquals("0", debtBefore.child("balance").text("amountMinor"))
        val historyBefore = call(HttpMethod.Get, history, owner).json(200)
        val groupId = UUID.fromString(group)
        suspend fun databaseState() = store.run(true) {
            scope(groupId)
            query("""SELECT next_sequence, next_queue_order,
                (SELECT count(*) FROM idempotency_records WHERE group_id=h.id)
                FROM households h WHERE h.id=?""", groupId) { listOf(it.getLong(1), it.getLong(2), it.getLong(3)) }.single()
        }
        val stateBefore = databaseState()
        val patch = obj("changeKind" to "FINANCIAL", "expectedVersion" to 1, "quantity" to 1,
            "totalCostMinor" to 101, "mode" to "PERSONAL")
        val key = UUID.randomUUID()
        assertEquals("FORMER_MEMBER_RESTORATION", call(HttpMethod.Patch, path, owner, patch, key).json(409).text("code"))
        assertEquals("FORMER_MEMBER_RESTORATION", call(HttpMethod.Delete, "$path?expectedVersion=1", owner).json(409).text("code"))
        assertEquals(first, call(HttpMethod.Get, path, owner).json(200))
        assertEquals(debtBefore["items"], call(HttpMethod.Get, debts, owner).json(200)["items"])
        assertEquals(historyBefore["items"], call(HttpMethod.Get, history, owner).json(200)["items"])
        assertEquals(stateBefore, databaseState())

        join(group, owner, former)
        assertEquals("PERSONAL", call(HttpMethod.Patch, path, owner, patch, key).json(200)
            .child("currentPeriod").text("mode"))
        assertEquals("100", call(HttpMethod.Get, debts, owner).json(200).child("balance").text("amountMinor"))
    }

    @Test
    fun formerMemberInPurchaseHistoryDoesNotBlockCorrection() = integration { _, _ ->
        val owner = register()
        val former = register()
        val group = group(owner)
        join(group, owner, former)
        val prefix = "groups/$group"
        val lot = call(HttpMethod.Post, "$prefix/purchases", former, obj("name" to "Молоко", "unit" to "PCS",
            "quantity" to 2, "totalCostMinor" to 0, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to "EQUAL", "participantUserIds" to listOf(former.id))).json(201)
        assertEquals(204, call(HttpMethod.Post, "$prefix/leave", former).status.value)
        val path = "$prefix/purchases/${lot.text("id")}"
        val fixed = call(HttpMethod.Patch, path, owner, obj("changeKind" to "FINANCIAL", "expectedVersion" to 1,
            "quantity" to 2, "totalCostMinor" to 100, "mode" to "PERSONAL")).json(200)
        assertEquals(former.id, fixed.text("authorUserId"))
        assertEquals(204, call(HttpMethod.Delete, "$path?expectedVersion=2", owner).status.value)
    }

    @Test
    fun stockPageMatchesIndividualCardsAndPreservesFilters() = integration { _, _ ->
        val owner = register()
        val group = group(owner)
        val prefix = "groups/$group/purchases"
        val equal = call(HttpMethod.Post, prefix, owner, obj("name" to "Йогурт", "unit" to "PCS",
            "quantity" to 3, "totalCostMinor" to 101, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to "EQUAL", "participantUserIds" to listOf(owner.id))).json(201)
        val disposable = purchase(group, owner, 2, "PERSONAL")
        val removed = purchase(group, owner, 1, "PERSONAL")
        assertEquals(204, call(HttpMethod.Delete, "$prefix/${removed.text("id")}?expectedVersion=1", owner).status.value)
        call(HttpMethod.Post, "$prefix/${disposable.text("id")}/dispositions", owner,
            obj("periodId" to disposable.child("currentPeriod").text("id"), "kind" to "GIVE_TO_GROUP")).json(201)
        suspend fun items(query: String) = call(HttpMethod.Get, "$prefix?$query", owner).json(200).getValue("items").jsonArray
        val all = items("stock=ALL")
        assertEquals(3, all.size)
        val cards = all.map { item -> call(HttpMethod.Get, "$prefix/${item.jsonObject.text("id")}", owner).json(200) }
        assertEquals(cards, all.toList())
        val firstPage = call(HttpMethod.Get, "$prefix?stock=ALL&limit=2", owner).json(200)
        assertEquals("2", firstPage.text("nextOffset"))
        assertEquals(all.take(2), firstPage.getValue("items").jsonArray.toList())
        assertEquals(all.drop(2), items("stock=ALL&limit=2&offset=2").toList())
        assertEquals(listOf(equal), items("mode=EQUAL&ownerUserId=${owner.id}").toList())
        assertEquals("GROUP", items("ownerKind=GROUP").single().jsonObject.child("currentPeriod").text("ownerKind"))
    }

    @Test
    fun inFlightKeyReturnsConflictAndCanBeRetried() = integration { store, _ ->
        val owner = register()
        val key = UUID.randomUUID()
        val body = obj("name" to "Комната")
        val locked = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        coroutineScope {
            val holder = async {
                store.run {
                    query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                        "${owner.id}/createGroup/$key") { }
                    locked.complete(Unit)
                    check(release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                }
            }
            try {
                kotlinx.coroutines.withTimeout(5000) { locked.await() }
                val conflict = call(HttpMethod.Post, "groups", owner, body, key).json(409)
                assertEquals("IDEMPOTENCY_IN_PROGRESS", conflict.text("code"))
            } finally { release.countDown() }
            holder.await()
        }
        val created = call(HttpMethod.Post, "groups", owner, body, key).json(201)
        assertEquals(created, call(HttpMethod.Post, "groups", owner, body, key).json(201))
    }

    @Test
    fun financialPatchRejectsUnitAndPreservesOriginalTerms() = integration { _, _ ->
        val owner = register()
        val group = group(owner)
        val lot = purchase(group, owner, 3, "PERSONAL")
        val path = "groups/$group/purchases/${lot.text("id")}"
        val patch = obj("changeKind" to "FINANCIAL", "expectedVersion" to 1, "unit" to "ML",
            "quantity" to 500, "totalCostMinor" to 400, "mode" to "PERSONAL")
        call(HttpMethod.Patch, path, owner, patch).json(422)
        assertEquals(lot, call(HttpMethod.Get, path, owner).json(200))
    }

    @Test
    fun changedDeleteRequestConflictsAfterGroupDeletion() = integration { _, _ ->
        val owner = register()
        val path = "groups/${group(owner)}"
        val key = UUID.randomUUID()
        assertEquals(204, call(HttpMethod.Delete, path, owner, key = key).status.value)
        val response = call(HttpMethod.Delete, "$path?retry=1", owner, key = key).json(409)
        assertEquals("IDEMPOTENCY_CONFLICT", response.text("code"))
    }

    @Test
    fun accountTokensAndPasswordReset() = integration { _, mail ->
        val user = register()
        assertEquals(user.id, call(HttpMethod.Get, "me", user).json(200).text("id"))
        val signedIn = call(HttpMethod.Post, "auth/login", body = obj("email" to user.email, "password" to password)).json(200)
        val refreshed = call(HttpMethod.Post, "auth/refresh", body = obj("refreshToken" to user.refresh)).json(200)
        assertEquals(user.refresh, refreshed.text("refreshToken"))
        assertEquals(204, call(HttpMethod.Post, "auth/logout", user).status.value)
        call(HttpMethod.Get, "me", user).json(401)
        call(HttpMethod.Post, "auth/refresh", body = obj("refreshToken" to user.refresh)).json(401)
        call(HttpMethod.Post, "auth/password-reset-requests", body = obj("email" to user.email)).json(202)
        val token = mail.remove()
        val reset = obj("token" to token, "newPassword" to "new-test-password!")
        assertEquals(204, call(HttpMethod.Post, "auth/password-resets", body = reset).status.value)
        call(HttpMethod.Post, "auth/password-resets", body = reset).json(422)
        call(HttpMethod.Get, "me", user.copy(access = signedIn.text("accessToken"))).json(401)
        call(HttpMethod.Post, "auth/login", body = obj("email" to user.email, "password" to "new-test-password!")).json(200)
    }

    @Test
    fun groupIsolationCrudAndReplay() = integration { store, _ ->
        val user = register()
        val outsider = register()
        val group = group(user)
        call(HttpMethod.Get, "groups/$group", outsider).json(404)
        val key = UUID.randomUUID()
        val body = obj("name" to "Идемпотентная группа")
        val created = call(HttpMethod.Post, "groups", user, body, key).json(201)
        assertEquals(created, call(HttpMethod.Post, "groups", user, body, key).json(201))
        assertEquals("IDEMPOTENCY_CONFLICT", call(HttpMethod.Post, "groups", user, obj("name" to "Другая"), key).json(409).text("code"))
        val lot = purchase(group, user, 3, "PERSONAL").text("id")
        val path = "groups/$group/purchases/$lot"
        val update = obj("changeKind" to "METADATA", "expectedVersion" to 1, "name" to "Кефир")
        assertEquals("Кефир", call(HttpMethod.Patch, path, user, update).json(200).text("name"))
        val lotId = UUID.fromString(lot)
        val groups = UUID.fromString(group)
        store.run(true) {
            assertTrue(query("SELECT id FROM purchase_lots WHERE id=?", lotId) { true }.isEmpty())
            scope(UUID.randomUUID())
            assertTrue(query("SELECT id FROM purchase_lots WHERE id=?", lotId) { true }.isEmpty())
            scope(groups)
            assertEquals(listOf(true), query("SELECT id FROM purchase_lots WHERE id=?", lotId) { true })
        }
        assertEquals(204, call(HttpMethod.Delete, "$path?expectedVersion=2", user).status.value)
        assertEquals("DELETED", call(HttpMethod.Get, path, user).json(200).text("state"))
        val deleteKey = UUID.randomUUID()
        repeat(2) { assertEquals(204, call(HttpMethod.Delete, "groups/$group", user, key = deleteKey).status.value) }
    }

    @Test
    fun consumptionCancellationAndRepayment() = integration { _, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val lot = purchase(group, owner, 3, "BY_CONSUMPTION")
        val groupPath = "groups/$group"
        val consume = "$groupPath/purchases/${lot.text("id")}/consumptions"
        val body = obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)
        suspend fun consumeOne() = call(HttpMethod.Post, consume, member, body).json(201).child("consumption")
        val first = consumeOne()
        assertEquals("33", first.text("costMinor"))
        val second = consumeOne()
        val cancel = "$groupPath/consumptions/${second.text("id")}/cancellation"
        val reason = obj("reason" to "Ошибка")
        call(HttpMethod.Post, cancel, owner, reason).json(403)
        val cancelled = call(HttpMethod.Post, cancel, member, reason).json(201).child("cancellation")
        call(HttpMethod.Post, cancel, member, reason).json(200)
        val history = call(HttpMethod.Get, "$groupPath/history?kind=RECORD_CONSUMPTION", member).json(200)
        val historicalConsumption = history.getValue("items").jsonArray.map { it.jsonObject.child("details").child("operation") }
            .single { it.text("id") == second.text("id") }
        assertEquals(cancelled.text("id"), historicalConsumption.text("cancellationId"))
        assertEquals("33", consumeOne().text("costMinor"))
        assertEquals("34", consumeOne().text("costMinor"))
        val request = call(HttpMethod.Post, "$groupPath/debt-operations", member, obj("kind" to "REPAYMENT",
            "debtorUserId" to member.id, "creditorUserId" to owner.id, "amountMinor" to 50)).json(201).child("operation")
        val endpoint = "$groupPath/debt-operations/${request.text("id")}/decision"
        val decision = obj("decision" to "CONFIRM", "expectedVersion" to 1)
        call(HttpMethod.Post, endpoint, member, decision).json(403)
        val confirmed = call(HttpMethod.Post, endpoint, owner, decision).json(200)
        assertEquals(listOf("33", "17"), confirmed.getValue("allocations").jsonArray.map { it.jsonObject.text("amountMinor") })
        assertEquals("50", confirmed.child("balance").text("amountMinor"))
        call(HttpMethod.Post, "$groupPath/debt-operations", owner, obj("kind" to "FORGIVENESS",
            "debtorUserId" to member.id, "creditorUserId" to owner.id, "amountMinor" to 10)).json(201)
        assertEquals(confirmed, call(HttpMethod.Post, endpoint, owner, decision).json(200))
        val detail = call(HttpMethod.Get, "$groupPath/debt-operations/${request.text("id")}", owner).json(200)
        assertEquals("40", detail.child("balance").text("amountMinor"))
        val settledId = first.text("id")
        val blocked = call(HttpMethod.Post, "$groupPath/consumptions/$settledId/cancellation", member, reason)
        assertEquals("CANCELLATION_FORBIDDEN", blocked.json(409).text("code"))
        assertEquals("40", call(HttpMethod.Get, endpoint.removeSuffix("/decision"), owner).json(200)
            .child("balance").text("amountMinor"))

    }

    @Test
    fun confirmsAcceptanceLedgerAndKeepsDebtThroughBuyout() = integration { _, _ ->
        val seller = register()
        val buyer = register()
        val group = group(seller)
        join(group, seller, buyer)
        val prefix = "groups/$group"
        suspend fun stock(name: String, unit: String, quantity: Int, cost: Int, mode: String) =
            call(HttpMethod.Post, "$prefix/purchases", seller, JsonObject(obj(
                "name" to name, "unit" to unit, "quantity" to quantity, "totalCostMinor" to cost,
                "purchaseDate" to "2026-12-17", "payerUserId" to seller.id, "mode" to mode,
            ) + if (mode == "EQUAL") obj("participantUserIds" to listOf(seller.id, buyer.id)) else emptyMap())).json(201)
        suspend fun balance(expected: String) {
            val debt = call(HttpMethod.Get, "$prefix/debts/${seller.id}", buyer).json(200).child("balance")
            assertEquals(expected, debt.text("amountMinor"))
            assertEquals(buyer.id, debt.text("debtorUserId"))
        }

        stock("Яйца", "PCS", 10, 12000, "EQUAL")
        balance("6000")
        val cheese = stock("Сыр", "G", 300, 30000, "BY_CONSUMPTION")
        balance("6000")
        val cheesePath = "$prefix/purchases/${cheese.text("id")}"
        val cheesePeriod = cheese.child("currentPeriod").text("id")
        val quote = call(HttpMethod.Get, "$cheesePath/consumptions/preview?periodId=$cheesePeriod&quantity=50", buyer).json(200)
        assertEquals("5000", quote.text("costMinor"))
        assertEquals("11000", quote.text("balanceAfterMinor"))
        val use = call(HttpMethod.Post, "$cheesePath/consumptions", buyer,
            obj("periodId" to cheesePeriod, "quantity" to 50, "expectedCostMinor" to 5000,
                "expectedBalanceAfterMinor" to 11000)).json(201).child("consumption")
        balance("11000")
        val history = call(HttpMethod.Get, "$prefix/history?kind=RECORD_CONSUMPTION", buyer).json(200)
        assertEquals("G", history.getValue("items").jsonArray.single().jsonObject.child("details").text("unit"))
        val cancel = call(HttpMethod.Post, "$prefix/consumptions/${use.text("id")}/cancellation", buyer,
            obj("reason" to "Ошибка ввода")).json(201)
        assertEquals("300", cancel.child("period").text("remainingQuantity"))
        balance("6000")
        val refund = call(HttpMethod.Post, "$prefix/debt-operations", buyer, obj("kind" to "REPAYMENT",
            "debtorUserId" to buyer.id, "creditorUserId" to seller.id, "amountMinor" to 2000)).json(201).child("operation")
        balance("6000")
        call(HttpMethod.Post, "$prefix/debt-operations/${refund.text("id")}/decision", seller,
            obj("decision" to "CONFIRM", "expectedVersion" to 1)).json(200)
        balance("4000")
        call(HttpMethod.Post, "$prefix/debt-operations", seller, obj("kind" to "FORGIVENESS",
            "debtorUserId" to buyer.id, "creditorUserId" to seller.id, "amountMinor" to 1000)).json(201)
        balance("3000")

        val milk = stock("Молоко", "ML", 1000, 10000, "PERSONAL")
        val offer = call(HttpMethod.Post, "$prefix/purchases/${milk.text("id")}/buyouts", buyer,
            obj("sourcePeriodId" to milk.child("currentPeriod").text("id"), "expectedOwnerUserId" to seller.id,
                "expectedRemainingQuantity" to 1000, "priceMinor" to 10000, "newMode" to "PERSONAL")).json(201)
        val actions = "$prefix/buyouts/${offer.text("id")}/actions"
        call(HttpMethod.Post, actions, seller, obj("action" to "ACCEPT", "expectedVersion" to 1)).json(200)
        call(HttpMethod.Post, actions, buyer, obj("action" to "MARK_PAID", "expectedVersion" to 2)).json(200)
        val complete = call(HttpMethod.Post, actions, seller, obj("action" to "CONFIRM_PAYMENT", "expectedVersion" to 3)).json(200)
        assertEquals(buyer.id, complete.child("period").text("ownerUserId"))
        assertEquals("1000", complete.child("period").text("remainingQuantity"))
        balance("3000")
    }

    @Test
    fun completedBuyoutOpensNewValuationAndClosesCancellation() = integration { _, _ ->
        val seller = register()
        val buyer = register()
        val rival = register()
        val group = group(seller)
        join(group, seller, buyer)
        join(group, seller, rival)
        val lot = purchase(group, seller, 4, "PERSONAL")
        val prefix = "groups/$group"
        val path = "$prefix/purchases/${lot.text("id")}"
        val source = lot.child("currentPeriod").text("id")
        val consumed = call(HttpMethod.Post, "$path/consumptions", seller,
            obj("periodId" to source, "quantity" to 1)).json(201).child("consumption")
        val offer = obj("sourcePeriodId" to source, "expectedOwnerUserId" to seller.id,
            "expectedRemainingQuantity" to 3, "priceMinor" to 120, "newMode" to "BY_CONSUMPTION")
        val proposed = call(HttpMethod.Post, "$path/buyouts", buyer, offer).json(201)
        assertEquals("Йогурт", proposed.text("productName"))
        assertEquals("PCS", proposed.text("productUnit"))
        call(HttpMethod.Post, "$path/buyouts", buyer, offer).json(409)
        val competing = call(HttpMethod.Post, "$path/buyouts", rival, offer).json(201)
        val actions = "$prefix/buyouts/${proposed.text("id")}/actions"
        suspend fun action(user: User, action: String, version: Int) = call(HttpMethod.Post, actions, user,
            obj("action" to action, "expectedVersion" to version)).json(200)
        suspend fun acceptRival() = call(HttpMethod.Post, "$prefix/buyouts/${competing.text("id")}/actions", seller,
            obj("action" to "ACCEPT", "expectedVersion" to 1))
        action(seller, "ACCEPT", 1)
        assertEquals("INVALID_STATE", acceptRival().json(409).text("code"))
        action(buyer, "MARK_PAID", 2)
        val completed = action(seller, "CONFIRM_PAYMENT", 3)
        assertEquals("COMPLETED", completed.child("buyout").text("state"))
        assertEquals("STALE_REQUEST", acceptRival().json(409).text("code"))
        assertEquals("75", completed.child("transfer").text("sourceCostMinor"))
        assertEquals("120", completed.child("period").text("remainingCostMinor"))
        assertEquals(buyer.id, completed.child("period").text("ownerUserId"))
        assertEquals(completed, action(seller, "CONFIRM_PAYMENT", 3))
        val bought = call(HttpMethod.Get, path, seller).json(200)
        assertEquals(seller.id, bought.text("payerUserId"))
        val version = bought.text("version").toLong()
        val newPeriod = completed.child("period").text("id")
        call(HttpMethod.Patch, path, seller,
            obj("changeKind" to "METADATA", "expectedVersion" to version, "name" to "Другое название")).json(403)
        call(HttpMethod.Post, "$path/dispositions", seller,
            obj("periodId" to newPeriod, "kind" to "DISCARD", "quantity" to 1)).json(403)
        call(HttpMethod.Delete, "$path?expectedVersion=$version", seller).json(409)
        val preview = "$path/consumptions/preview?periodId=$newPeriod&quantity=1"
        val quote = call(HttpMethod.Get, preview, seller).json(200)
        assertEquals("40", quote.text("costMinor"))
        assertEquals("0", quote.text("balanceBeforeMinor"))
        assertEquals("40", quote.text("balanceAfterMinor"))
        val stale = obj("periodId" to newPeriod, "quantity" to 1, "expectedCostMinor" to 40,
            "expectedBalanceAfterMinor" to 39)
        assertEquals("VERSION_CONFLICT", call(HttpMethod.Post, "$path/consumptions", seller, stale).json(409).text("code"))
        assertEquals(quote, call(HttpMethod.Get, preview, seller).json(200))
        val afterBuyout = call(HttpMethod.Post, "$path/consumptions", seller,
            obj("periodId" to newPeriod, "quantity" to 1, "expectedCostMinor" to 40,
                "expectedBalanceAfterMinor" to 40)).json(201)
        val charge = afterBuyout.getValue("charges").jsonArray.single().jsonObject
        assertEquals("40", charge.text("amountMinor"))
        assertEquals(buyer.id, charge.text("creditorUserId"))
        assertEquals(seller.id, charge.text("debtorUserId"))
        assertEquals("80", call(HttpMethod.Get, preview, seller).json(200).text("balanceAfterMinor"))
        assertEquals("CANCELLATION_FORBIDDEN", call(HttpMethod.Post,
            "$prefix/consumptions/${consumed.text("id")}/cancellation", seller,
            obj("reason" to "Ошибка")).json(409).text("code"))
    }

    @Test
    fun equalRoundingAndStaleDebtDecisions() = integration { _, _ ->
        val seller = register()
        val buyer = register()
        val group = group(seller)
        join(group, seller, buyer)
        val prefix = "groups/$group"
        val body = obj("name" to "Йогурт", "unit" to "PCS", "quantity" to 3, "totalCostMinor" to 101,
            "purchaseDate" to "2026-11-30", "payerUserId" to seller.id, "mode" to "EQUAL",
            "participantUserIds" to listOf(seller.id, buyer.id))
        repeat(2) { index ->
            val shares = call(HttpMethod.Post, "$prefix/purchases", seller, body).json(201)
                .child("currentPeriod").getValue("shares").jsonArray.associate {
                    it.jsonObject.text("userId") to it.jsonObject.text("amountMinor")
                }
            assertEquals(if (index == 0) "51" else "50", shares[seller.id])
            assertEquals(if (index == 0) "50" else "51", shares[buyer.id])
        }
        fun request(kind: String, amount: Int) = obj("kind" to kind, "debtorUserId" to buyer.id,
            "creditorUserId" to seller.id, "amountMinor" to amount)
        val pending = call(HttpMethod.Post, "$prefix/debt-operations", buyer, request("REPAYMENT", 101))
            .json(201).child("operation")
        val requestPath = "$prefix/debt-operations/${pending.text("id")}"
        call(HttpMethod.Post, "$prefix/debt-operations", seller, request("FORGIVENESS", 1)).json(201)
        val key = UUID.randomUUID()
        val decision = obj("decision" to "CONFIRM", "expectedVersion" to 1)
        val conflict = call(HttpMethod.Post, "$requestPath/decision", seller, decision, key).json(409)
        assertEquals("DEBT_CHANGED", conflict.text("code"))
        assertEquals(conflict, call(HttpMethod.Post, "$requestPath/decision", seller, decision, key).json(409))
        val resolved = call(HttpMethod.Get, requestPath, seller).json(200)
        assertEquals("REJECTED", resolved.child("operation").text("state"))
        assertTrue(resolved.getValue("allocations").jsonArray.isEmpty())
        assertEquals("100", resolved.child("balance").text("amountMinor"))
    }

    @Test
    fun financialEditKeepsVoidedChargeSource() = integration { _, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val path = "groups/$group"
        val lot = call(HttpMethod.Post, "$path/purchases", owner, obj("name" to "Молоко", "unit" to "ML",
            "quantity" to 1000, "totalCostMinor" to 100, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to "EQUAL", "participantUserIds" to listOf(member.id))).json(201)
        call(HttpMethod.Patch, "$path/purchases/${lot.text("id")}", owner, obj("changeKind" to "FINANCIAL",
            "expectedVersion" to 1, "quantity" to 1000, "totalCostMinor" to 100, "mode" to "PERSONAL")).json(200)
        val debt = call(HttpMethod.Get, "$path/debts/${owner.id}", member).json(200)
        val charge = debt.getValue("items").jsonArray.single().jsonObject
        assertEquals("EQUAL", charge.child("source").text("mode"))
        assertEquals("true", charge.child("charge").text("voided"))
        assertEquals("0", debt.child("balance").text("amountMinor"))
    }

    @Test
    fun catalogErrorsAndManualPurchaseAreIndependent() = integration { _, _ ->
        val user = register()
        assertEquals("Йогурт", call(HttpMethod.Get, "catalog/products/12345678", user).json(200).text("name"))
        for ((barcode, status, code) in listOf(
            Triple("a1234567", 422, "VALIDATION_ERROR"), Triple("12345679", 404, "CATALOG_NOT_FOUND"),
            Triple("12345680", 503, "UPSTREAM_UNAVAILABLE"), Triple("12345681", 504, "UPSTREAM_TIMEOUT")
        )) {
            assertEquals(code, call(HttpMethod.Get, "catalog/products/$barcode", user).json(status).text("code"))
        }
        assertEquals("Йогурт", purchase(group(user), user, 1, "PERSONAL").text("name"))
        assertEquals(204, call(HttpMethod.Post, "auth/logout", user).status.value)
        call(HttpMethod.Get, "catalog/products/12345678", user).json(401)
    }

    @Test
    fun loginRateLimitAndCommonErrors() = integration { _, _ ->
        val body = obj("email" to "incorrect@example.org", "password" to password)
        repeat(10) { call(HttpMethod.Post, "auth/login", body = body).json(401) }
        val limited = call(HttpMethod.Post, "auth/login", body = body)
        assertEquals("RATE_LIMITED", limited.json(429).text("code"))
        assertTrue(limited.headers[HttpHeaders.RetryAfter]!!.toInt() in 1..60)
        val malformed = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("{")
        }
        assertEquals("MALFORMED_JSON", malformed.json(400).text("code"))
        val invalidLiteral = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"displayName":unquoted}""")
        }
        assertEquals("MALFORMED_JSON", invalidLiteral.json(400).text("code"))
        val tooLarge = client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(" ".repeat(65537))
        }
        assertEquals("PAYLOAD_TOO_LARGE", tooLarge.json(413).text("code"))
        call(HttpMethod.Post, "auth/register").json(415)
        call(HttpMethod.Post, "auth/register", body = obj("unknown" to true)).json(422)
    }

    @Test
    fun offsetReversalRestoresOnlyCounterDebt() = integration { _, _ ->
        val anna = register()
        val boris = register()
        val group = group(anna)
        join(group, anna, boris)
        val prefix = "groups/$group"
        val firstLot = purchase(group, anna, 1, "BY_CONSUMPTION")
        val secondLot = call(HttpMethod.Post, "$prefix/purchases", boris, obj("name" to "Хлеб", "unit" to "PCS",
            "quantity" to 1, "totalCostMinor" to 60, "purchaseDate" to "2026-11-30",
            "payerUserId" to boris.id, "mode" to "BY_CONSUMPTION")).json(201)
        suspend fun consume(lot: JsonObject, user: User) =
            call(HttpMethod.Post, "$prefix/purchases/${lot.text("id")}/consumptions", user,
                obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)).json(201).child("consumption")
        consume(firstLot, boris)
        val opposite = consume(secondLot, anna)
        val debt = "$prefix/debts/${anna.id}"
        assertEquals("40", call(HttpMethod.Get, debt, boris).json(200).child("balance").text("amountMinor"))
        val cancellation = call(HttpMethod.Post, "$prefix/consumptions/${opposite.text("id")}/cancellation",
            anna, obj("reason" to "Ошибка")).json(201)
        assertEquals(1, cancellation.getValue("reversedOffsetIds").jsonArray.size)
        val details = call(HttpMethod.Get, debt, boris).json(200)
        assertEquals("100", details.child("balance").text("amountMinor"))
        val oldest = details.getValue("items").jsonArray.first().jsonObject
        assertEquals("100", oldest.child("charge").text("outstandingMinor"))
        assertEquals("60", oldest.getValue("offsets").jsonArray.single().jsonObject.child("offset").text("amountMinor"))
    }

    @Test
    fun buyoutBecomesStaleAndFreeGroupStockHasNoCharge() = integration { _, _ ->
        val seller = register()
        val buyer = register()
        val group = group(seller)
        join(group, seller, buyer)
        val prefix = "groups/$group"
        val lot = purchase(group, seller, 3, "PERSONAL")
        val path = "$prefix/purchases/${lot.text("id")}"
        val source = lot.child("currentPeriod").text("id")
        val proposed = call(HttpMethod.Post, "$path/buyouts", buyer,
            obj("sourcePeriodId" to source, "expectedOwnerUserId" to seller.id,
                "expectedRemainingQuantity" to 3, "priceMinor" to 120, "newMode" to "PERSONAL")).json(201)
        val buyout = "$prefix/buyouts/${proposed.text("id")}"
        call(HttpMethod.Post, "$buyout/actions", seller, obj("action" to "ACCEPT", "expectedVersion" to 1)).json(200)
        call(HttpMethod.Post, "$buyout/actions", buyer, obj("action" to "MARK_PAID", "expectedVersion" to 2)).json(200)
        call(HttpMethod.Post, "$path/dispositions", seller,
            obj("periodId" to source, "kind" to "DISCARD", "quantity" to 1)).json(201)
        val revised = call(HttpMethod.Post, "$path/buyouts", buyer,
            obj("sourcePeriodId" to source, "expectedOwnerUserId" to seller.id,
                "expectedRemainingQuantity" to 2, "priceMinor" to 80, "newMode" to "PERSONAL")).json(201)
        assertNotEquals(proposed.text("id"), revised.text("id"))
        val confirm = obj("action" to "CONFIRM_PAYMENT", "expectedVersion" to 3)
        assertEquals("STALE_REQUEST", call(HttpMethod.Post, "$buyout/actions", seller, confirm).json(409).text("code"))
        val stale = call(HttpMethod.Get, buyout, buyer).json(200)
        assertEquals("STALE", stale.text("state"))
        assertEquals(JsonNull, stale["transferId"])
        val donated = call(HttpMethod.Post, "$path/dispositions", seller,
            obj("periodId" to source, "kind" to "GIVE_TO_GROUP")).json(201).child("period")
        assertEquals("GROUP", donated.text("ownerKind"))
        assertEquals("0", donated.text("remainingCostMinor"))
        val consumed = call(HttpMethod.Post, "$path/consumptions", buyer,
            obj("periodId" to donated.text("id"), "quantity" to 1)).json(201)
        assertTrue(consumed.getValue("charges").jsonArray.isEmpty())
        assertEquals("0", consumed.child("consumption").text("costMinor"))
    }

    @Test
    fun exclusionRemovesStockAndCancelsBuyoutButKeepsHistory() = integration { _, _ ->
        val admin = register()
        val removed = register()
        val group = group(admin)
        join(group, admin, removed)
        val prefix = "groups/$group"
        val lot = purchase(group, removed, 3, "PERSONAL")
        val path = "$prefix/purchases/${lot.text("id")}"
        val source = lot.child("currentPeriod").text("id")
        val offered = call(HttpMethod.Post, "$path/buyouts", admin, obj("sourcePeriodId" to source,
            "expectedOwnerUserId" to removed.id, "expectedRemainingQuantity" to 3,
            "priceMinor" to 50, "newMode" to "PERSONAL")).json(201)
        assertEquals(204, call(HttpMethod.Delete, "$prefix/members/${removed.id}", admin).status.value)
        call(HttpMethod.Get, path, removed).json(404)
        val period = call(HttpMethod.Get, path, admin).json(200).child("currentPeriod")
        assertEquals(removed.id, period.text("ownerUserId"))
        assertEquals("0", period.text("remainingQuantity"))
        assertEquals("CANCELLED", call(HttpMethod.Get, "$prefix/buyouts/${offered.text("id")}", admin).json(200).text("state"))
        val history = call(HttpMethod.Get, "$prefix/history?lotId=${lot.text("id")}", admin).json(200)
        assertTrue(history.getValue("items").jsonArray.any { it.jsonObject.text("kind") == "TAKE" })
    }

    @Test
    fun simultaneousConsumptionCannotOverdrawStock() = integration { _, _ ->
        val owner = register()
        val group = group(owner)
        val lot = purchase(group, owner, 1, "PERSONAL")
        val path = "groups/$group/purchases/${lot.text("id")}"
        val body = obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)
        val statuses = coroutineScope {
            List(2) { async { call(HttpMethod.Post, "$path/consumptions", owner, body).status.value } }.map { it.await() }
        }
        assertEquals(listOf(201, 409), statuses.sorted())
        assertEquals("0", call(HttpMethod.Get, path, owner).json(200).child("currentPeriod").text("remainingQuantity"))
    }

    @Test
    fun stalePurchaseEditAndDeletionPreserveNewerVersion() = integration { _, _ ->
        val owner = register()
        val group = group(owner)
        val lot = purchase(group, owner, 2, "PERSONAL")
        val prefix = "groups/$group"
        val path = "$prefix/purchases/${lot.text("id")}"
        val updated = call(HttpMethod.Patch, path, owner, obj("changeKind" to "METADATA",
            "expectedVersion" to 1, "name" to "Кефир")).json(200)
        val history = call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"]
        val edit = obj("changeKind" to "FINANCIAL", "expectedVersion" to 1,
            "quantity" to 3, "totalCostMinor" to 203, "mode" to "BY_CONSUMPTION")
        val errors = listOf(call(HttpMethod.Patch, path, owner, edit), call(HttpMethod.Delete,
            "$path?expectedVersion=1", owner))
        for (response in errors) {
            val error = response.json(409)
            assertEquals("VERSION_CONFLICT", error.text("code"))
            assertEquals(lot.text("id"), error.child("current").text("resourceId"))
            assertEquals("2", error.child("current").text("currentVersion"))
        }
        assertEquals(updated, call(HttpMethod.Get, path, owner).json(200))
        assertEquals(history, call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"])
    }

    @Test
    fun rejectedBuyoutPaymentCanBeMarkedAgainAndConfirmedOnlyOnce() = integration { store, _ ->
        val seller = register()
        val buyer = register()
        val group = group(seller)
        join(group, seller, buyer)
        val prefix = "groups/$group"
        val lot = purchase(group, seller, 2, "PERSONAL")
        val path = "$prefix/purchases/${lot.text("id")}"
        val proposal = call(HttpMethod.Post, "$path/buyouts", buyer,
            obj("sourcePeriodId" to lot.child("currentPeriod").text("id"), "expectedOwnerUserId" to seller.id,
                "expectedRemainingQuantity" to 2, "priceMinor" to 101, "newMode" to "EQUAL",
                "participantUserIds" to listOf(seller.id))).json(201)
        val request = "$prefix/buyouts/${proposal.text("id")}"
        suspend fun action(actor: User, name: String, version: Int) = call(HttpMethod.Post, "$request/actions", actor,
            obj("action" to name, "expectedVersion" to version))
        assertEquals("INVALID_STATE", action(buyer, "MARK_PAID", 1).json(409).text("code"))
        assertEquals(proposal, call(HttpMethod.Get, request, buyer).json(200))
        assertEquals("ACCEPTED", action(seller, "ACCEPT", 1).json(200).child("buyout").text("state"))
        val stale = action(buyer, "MARK_PAID", 1).json(409)
        assertEquals("VERSION_CONFLICT", stale.text("code"))
        assertEquals("2", stale.child("current").text("currentVersion"))
        assertEquals("PAYMENT_MARKED", action(buyer, "MARK_PAID", 2).json(200).child("buyout").text("state"))
        assertEquals("FORBIDDEN", action(buyer, "CONFIRM_PAYMENT", 3).json(403).text("code"))
        val rejected = action(seller, "REJECT_PAYMENT", 3).json(200).child("buyout")
        assertEquals("PAYMENT_REJECTED", rejected.text("state"))
        assertEquals("INVALID_STATE", action(seller, "CONFIRM_PAYMENT", 4).json(409).text("code"))
        assertEquals(rejected, call(HttpMethod.Get, request, seller).json(200))
        assertEquals(lot, call(HttpMethod.Get, path, seller).json(200))
        val debt = "$prefix/debts/${buyer.id}"
        assertEquals("0", call(HttpMethod.Get, debt, seller).json(200).child("balance").text("amountMinor"))
        assertEquals("PAYMENT_MARKED", action(buyer, "MARK_PAID", 4).json(200).child("buyout").text("state"))
        suspend fun confirm() = action(seller, "CONFIRM_PAYMENT", 5).json(200)
        val results = together(::confirm, ::confirm)
        assertEquals(results.first(), results.last())
        val result = results.first()
        assertEquals("COMPLETED", result.child("buyout").text("state"))
        assertEquals(buyer.id, result.child("period").text("ownerUserId"))
        assertEquals("101", result.child("period").text("remainingCostMinor"))
        assertEquals(result.child("period"), call(HttpMethod.Get, path, seller).json(200).child("currentPeriod"))
        val balance = call(HttpMethod.Get, debt, seller).json(200).child("balance")
        assertEquals("101", balance.text("amountMinor"))
        assertEquals(seller.id, balance.text("debtorUserId"))
        store.run(true) {
            val id = UUID.fromString(group)
            scope(id)
            assertEquals(1L, query("SELECT count(*) FROM stock_operations WHERE group_id=? AND buyout_request_id=?",
                id, UUID.fromString(proposal.text("id"))) { it.getLong(1) }.single())
        }
    }

    @Test
    fun concurrentRepaymentAndForgivenessCannotSettleTheSameChargeTwice() = integration { store, _ ->
        val creditor = register()
        val debtor = register()
        val group = group(creditor)
        join(group, creditor, debtor)
        val prefix = "groups/$group"
        val lot = purchase(group, creditor, 1, "BY_CONSUMPTION")
        val consumption = call(HttpMethod.Post, "$prefix/purchases/${lot.text("id")}/consumptions", debtor,
            obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)).json(201)
        val charge = consumption.getValue("charges").jsonArray.single().jsonObject
        val requests = listOf("REPAYMENT", "FORGIVENESS").map { kind ->
            call(HttpMethod.Post, "$prefix/debt-operations", debtor, obj("kind" to kind, "debtorUserId" to debtor.id,
                "creditorUserId" to creditor.id, "amountMinor" to 100)).json(201).child("operation")
        }
        fun path(op: JsonObject) = "$prefix/debt-operations/${op.text("id")}"
        suspend fun decide(op: JsonObject, version: Int) = call(HttpMethod.Post, "${path(op)}/decision", creditor,
            obj("decision" to "CONFIRM", "expectedVersion" to version))
        val versionError = decide(requests.first(), 2).json(409)
        assertEquals("VERSION_CONFLICT", versionError.text("code"))
        assertEquals("1", versionError.child("current").text("currentVersion"))
        val responses = together({ decide(requests.first(), 1) }, { decide(requests.last(), 1) })
        assertEquals(listOf(200, 409), responses.map { it.status.value }.sorted())
        for ((op, response) in requests.zip(responses)) {
            val saved = call(HttpMethod.Get, path(op), creditor).json(200)
            assertEquals("0", saved.child("balance").text("amountMinor"))
            val allocations = saved.getValue("allocations").jsonArray
            if (response.status.value == 200) {
                val result = response.json(200)
                assertEquals("CONFIRMED", saved.child("operation").text("state"))
                assertEquals(result["allocations"], allocations)
                assertEquals(charge.text("id"), allocations.single().jsonObject.text("chargeId"))
                assertEquals("100", allocations.single().jsonObject.text("amountMinor"))
                assertEquals(result, decide(op, 1).json(200))
            } else {
                val error = response.json(409)
                val state = if (op.text("kind") == "REPAYMENT") "REJECTED" else "STALE"
                assertEquals("DEBT_CHANGED", error.text("code"))
                assertEquals(state, error.child("current").text("state"))
                assertEquals(state, saved.child("operation").text("state"))
                assertTrue(allocations.isEmpty())
            }
        }
        store.run(true) {
            val id = UUID.fromString(group)
            scope(id)
            assertEquals(listOf(100L), query("SELECT amount_minor FROM settlement_allocations WHERE group_id=?",
                id) { it.getLong(1) })
        }
    }

    @Test
    fun concurrentReplayConsumesAndChargesOnce() = integration { _, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val lot = purchase(group, owner, 3, "BY_CONSUMPTION")
        val prefix = "groups/$group"
        val path = "$prefix/purchases/${lot.text("id")}"
        val key = UUID.randomUUID()
        val body = obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)
        suspend fun consume() = call(HttpMethod.Post, "$path/consumptions", member, body, key)
        val responses = together(::consume, ::consume)
        val replay = consume().json(201)
        assertTrue(responses.any { it.status.value == 201 })
        for (response in responses) {
            if (response.status.value == 201) assertEquals(replay, response.json(201))
            else assertEquals("IDEMPOTENCY_IN_PROGRESS", response.json(409).text("code"))
        }
        assertEquals("33", replay.child("consumption").text("costMinor"))
        val period = call(HttpMethod.Get, path, member).json(200).child("currentPeriod")
        assertEquals("2", period.text("remainingQuantity"))
        assertEquals("67", period.text("remainingCostMinor"))
        val debt = call(HttpMethod.Get, "$prefix/debts/${owner.id}", member).json(200)
        assertEquals("33", debt.child("balance").text("amountMinor"))
        val events = call(HttpMethod.Get, "$prefix/history?kind=RECORD_CONSUMPTION", member).json(200)
        assertEquals(replay.child("consumption").text("id"), events.getValue("items").jsonArray.single()
            .jsonObject.child("details").child("operation").text("id"))
    }

    @Test
    fun debtOverflowRollsBackStockValuationAndCharge() = integration { store, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val prefix = "groups/$group"
        val maximum = Long.MAX_VALUE
        val large = call(HttpMethod.Post, "$prefix/purchases", owner, obj("name" to "Рис", "unit" to "G",
            "quantity" to maximum, "totalCostMinor" to maximum, "purchaseDate" to "2026-11-30",
            "payerUserId" to owner.id, "mode" to "BY_CONSUMPTION")).json(201)
        suspend fun consume(lot: JsonObject, quantity: Long) = call(HttpMethod.Post,
            "$prefix/purchases/${lot.text("id")}/consumptions", member,
            obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to quantity))
        val first = consume(large, maximum).json(201)
        assertEquals(maximum.toString(), first.child("consumption").text("costMinor"))
        assertEquals("0", first.child("period").text("remainingCostMinor"))
        val lot = purchase(group, owner, 1, "BY_CONSUMPTION")
        val history = call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"]
        suspend fun stockState() = store.run(true) {
            val id = UUID.fromString(group)
            scope(id)
            query("""SELECT next_sequence,
                (SELECT count(*) FROM stock_operations WHERE group_id=h.id),
                (SELECT count(*) FROM charges WHERE group_id=h.id),
                (SELECT count(*) FROM stock_cost_allocations WHERE group_id=h.id),
                (SELECT count(*) FROM idempotency_records WHERE group_id=h.id)
                FROM households h WHERE h.id=?""", id) { row -> (1..5).map { row.getLong(it) } }.single()
        }
        val before = stockState()
        assertEquals("INTEGER_OVERFLOW", consume(lot, 1).json(422).text("code"))
        assertEquals(before, stockState())
        assertEquals(lot, call(HttpMethod.Get, "$prefix/purchases/${lot.text("id")}", owner).json(200))
        assertEquals(history, call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"])
        assertEquals(maximum.toString(), call(HttpMethod.Get, "$prefix/debts/${owner.id}", member).json(200)
            .child("balance").text("amountMinor"))
    }

    @Test
    fun concurrentConsumptionAndDiscardConserveTheCostOfTheLot() = integration { store, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val lot = purchase(group, owner, 3, "BY_CONSUMPTION")
        val prefix = "groups/$group"
        val path = "$prefix/purchases/${lot.text("id")}"
        val periodId = lot.child("currentPeriod").text("id")
        val (consumed, discarded) = together({
            call(HttpMethod.Post, "$path/consumptions", member, obj("periodId" to periodId, "quantity" to 1)).json(201)
        }, {
            call(HttpMethod.Post, "$path/dispositions", owner,
                obj("periodId" to periodId, "kind" to "DISCARD", "quantity" to 2)).json(201)
        })
        val movementOrder = store.run(true) {
            val id = UUID.fromString(group)
            scope(id)
            query("SELECT kind FROM stock_operations WHERE group_id=? AND period_id=? ORDER BY sequence",
                id, UUID.fromString(periodId)) { it.getString(1) }
        }
        val consumedCost = when (movementOrder) {
            listOf("CONSUME", "DISCARD") -> 33
            listOf("DISCARD", "CONSUME") -> 34
            else -> kotlin.test.fail("Неожиданный порядок операций: $movementOrder")
        }
        assertEquals(consumedCost.toString(), consumed.child("consumption").text("costMinor"))
        assertEquals((100 - consumedCost).toString(), discarded.child("disposition").text("costMinor"))
        val period = call(HttpMethod.Get, path, owner).json(200).child("currentPeriod")
        assertEquals("0", period.text("remainingQuantity"))
        assertEquals("0", period.text("remainingCostMinor"))
        assertEquals(consumedCost.toString(), call(HttpMethod.Get, "$prefix/debts/${owner.id}", member).json(200)
            .child("balance").text("amountMinor"))
    }

    @Test
    fun purchaseValidatesIntegerBoundsAndAllowsFreeStock() = integration { _, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val prefix = "groups/$group"
        val path = "$prefix/purchases"
        val body = obj("name" to "Рис", "unit" to "G", "quantity" to 1, "totalCostMinor" to 0,
            "purchaseDate" to "2026-11-30", "payerUserId" to owner.id, "mode" to "BY_CONSUMPTION")
        val overflow = Json.parseToJsonElement("9223372036854775808")
        val history = call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"]
        for ((field, value, code) in listOf(
            Triple("quantity", JsonPrimitive(0), "VALIDATION_ERROR"),
            Triple("totalCostMinor", JsonPrimitive(-1), "VALIDATION_ERROR"),
            Triple("quantity", overflow, "INTEGER_OVERFLOW"),
            Triple("totalCostMinor", overflow, "INTEGER_OVERFLOW")
        )) {
            val invalid = JsonObject(body + (field to value))
            assertEquals(code, call(HttpMethod.Post, path, owner, invalid).json(422).text("code"))
        }
        assertTrue(call(HttpMethod.Get, "$path?stock=ALL", owner).json(200).getValue("items").jsonArray.isEmpty())
        assertEquals(history, call(HttpMethod.Get, "$prefix/history", owner).json(200)["items"])
        val lot = call(HttpMethod.Post, path, owner, body).json(201)
        val result = call(HttpMethod.Post, "$path/${lot.text("id")}/consumptions", member,
            obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)).json(201)
        assertEquals("0", result.child("consumption").text("costMinor"))
        assertTrue(result.getValue("charges").jsonArray.isEmpty())
        assertEquals("0", result.child("period").text("remainingQuantity"))
        assertEquals("0", call(HttpMethod.Get, "$prefix/debts/${owner.id}", member).json(200)
            .child("balance").text("amountMinor"))
    }

    @Test
    fun personalStockWritesRespectOwnerAndGroupScope() = integration { _, _ ->
        val owner = register()
        val member = register()
        val group = group(owner)
        join(group, owner, member)
        val other = group(member)
        val lot = purchase(group, owner, 1, "PERSONAL")
        val path = "purchases/${lot.text("id")}"
        val body = obj("periodId" to lot.child("currentPeriod").text("id"), "quantity" to 1)
        suspend fun history(groupId: String) = call(HttpMethod.Get, "groups/$groupId/history", member).json(200)["items"]
        val originalHistory = history(group)
        val otherHistory = history(other)
        assertEquals("FORBIDDEN", call(HttpMethod.Post, "groups/$group/$path/consumptions", member, body)
            .json(403).text("code"))
        assertEquals("NOT_FOUND", call(HttpMethod.Post, "groups/$other/$path/consumptions", member, body)
            .json(404).text("code"))
        assertEquals(lot, call(HttpMethod.Get, "groups/$group/$path", owner).json(200))
        assertEquals(originalHistory, history(group))
        assertEquals(otherHistory, history(other))
    }
}
