package nibby.catalog

import io.ktor.server.application.*
import io.ktor.server.routing.*
import nibby.auth.requireSession
import nibby.core.*

internal fun Route.catalogRoutes(catalog: Catalog, limit: RateLimit) {
    get("catalog/products/{barcode}") {
        val session = call.session()
        call.application.attributes[StoreKey].run(true) { requireSession(session) }
        call.enforce(limit, session.user.toString())
        val barcode = call.parameters["barcode"]?.takeIf { it.matches(barcodePattern) } ?: invalid("barcode")
        call.send(Reply(200, catalog.lookup(barcode)))
    }
}
