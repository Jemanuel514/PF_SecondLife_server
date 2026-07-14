package routes

import database.tables.*
import domain.valuesSets.CardType
import domain.models.PostPaymentRequest
import domain.valuesSets.PostState
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction

private enum class PaymentResult { Success, NotFound, Invalid, Conflict }

// PROTECTED ROUTES
fun Route.paymentRoutes() {
    post("/posts/{id}/payments") {
        val userId = call.currentUserId()
        val postId = call.uuidParam("id") ?: return@post call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )
        val request = call.receive<PostPaymentRequest>()

        runCatching { CardType.valueOf(request.cardType.name) }.getOrNull() ?: return@post call.respond(
            HttpStatusCode.BadRequest,
            "Invalid card type: ${request.cardType}"
        )

        val payment = transaction {
            val post = PostsTable.selectAll().where {
                PostsTable.id eq postId
            }.singleOrNull() ?: return@transaction PaymentResult.NotFound

            val currentState = post[PostsTable.state]
            val lockedBy = post[PostsTable.lockedBy]?.value

            if (currentState != PostState.BUSY || lockedBy != userId) {
                return@transaction PaymentResult.Invalid
            }

            PaymentsTable.insert {
                it[buyerId] = userId
                it[PaymentsTable.postId] = postId
                it[cardType] = request.cardType
                it[timestamp] = System.currentTimeMillis()
            }

            val rowsUpdated = PostsTable.update({
                (PostsTable.id eq postId) and
                (PostsTable.state eq PostState.BUSY)
            }) {
                it[state] = PostState.SOLD
                it[PostsTable.lockedBy] = null
            }

            if (rowsUpdated > 0) PaymentResult.Success else PaymentResult.Conflict
        }

        when (payment) {
            PaymentResult.Success -> call.respond(HttpStatusCode.Created)
            PaymentResult.NotFound -> call.respond(HttpStatusCode.NotFound, "Post not found")
            PaymentResult.Invalid -> call.respond(HttpStatusCode.Conflict, "Post is no longer available")
            PaymentResult.Conflict -> call.respond(HttpStatusCode.Conflict, "Post state changed concurrently")
        }
    }
}