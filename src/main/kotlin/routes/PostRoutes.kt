package routes

import database.isPostOwner
import database.tables.*
import domain.models.GetPaymentResponse
import domain.models.GetPostResponse
import domain.models.GetUserResponse
import domain.models.PatchPostRequest
import domain.models.PostPostRequest
import domain.models.PostPostResponse
import domain.models.PutPostRequest
import domain.valuesSets.ArticleType
import domain.valuesSets.PostState
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.math.BigDecimal
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction

// PUBLIC ROUTES
fun Route.publicPostRoutes() {
    get("/posts") {
        val posts = transaction {
            PostsTable
                .join(PaymentsTable, JoinType.LEFT, onColumn = PostsTable.id, otherColumn = PaymentsTable.postId)
                .join(UsersTable, JoinType.LEFT, onColumn = PostsTable.authorId, otherColumn = UsersTable.id)
                .selectAll().where {
                    (PostsTable.state neq PostState.SOLD) and
                    (PostsTable.state neq PostState.HIDDEN) and
                    (PostsTable.state neq PostState.DELETED)
                }.map { post ->
                    GetPostResponse(
                        id = post[PostsTable.id].value.toString(),
                        title = post[PostsTable.title],
                        type = post[PostsTable.type],
                        brand = post[PostsTable.brand],
                        size = post[PostsTable.size],
                        color = post[PostsTable.color],
                        observations = post[PostsTable.observations],
                        price = post[PostsTable.price].toPlainString(),
                        thumbnailPath = post[PostsTable.thumbnailPath],
                        state = post[PostsTable.state],
                        timestamp = post[PostsTable.timestamp],
                        author = GetUserResponse(
                            id = post[UsersTable.id].value.toString(),
                            username = post[UsersTable.username],
                            email = post[UsersTable.email],
                            active = post[UsersTable.active],
                        ),
                        payment = post.getOrNull(PaymentsTable.buyerId)?.let { buyerId ->
                            GetPaymentResponse(
                                buyerId = buyerId.value.toString(),
                                postId = post[PaymentsTable.postId].value.toString(),
                                cardType = post[PaymentsTable.cardType],
                                timestamp = post[PaymentsTable.timestamp],
                            )
                        }
                    )
                }
        }

        call.respond(posts)
    }

    get("/posts/{id}") {
        val postId = call.uuidParam("id") ?: return@get call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )

        val post = transaction {
            val post = PostsTable
                .join(PaymentsTable, JoinType.LEFT, onColumn = PostsTable.id, otherColumn = PaymentsTable.postId)
                .join(UsersTable, JoinType.LEFT, onColumn = PostsTable.authorId, otherColumn = UsersTable.id)
                .selectAll().where {
                    PostsTable.id eq postId
                }.singleOrNull() ?: return@transaction null

            GetPostResponse(
                id = post[PostsTable.id].value.toString(),
                title = post[PostsTable.title],
                type = post[PostsTable.type],
                brand = post[PostsTable.brand],
                size = post[PostsTable.size],
                color = post[PostsTable.color],
                observations = post[PostsTable.observations],
                price = post[PostsTable.price].toPlainString(),
                thumbnailPath = post[PostsTable.thumbnailPath],
                state = post[PostsTable.state],
                timestamp = post[PostsTable.timestamp],
                author = GetUserResponse(
                    id = post[UsersTable.id].value.toString(),
                    username = post[UsersTable.username],
                    email = post[UsersTable.email],
                    active = post[UsersTable.active],
                ),
                payment = post.getOrNull(PaymentsTable.buyerId)?.let { buyerId ->
                    GetPaymentResponse(
                        buyerId = buyerId.value.toString(),
                        postId = post[PaymentsTable.postId].value.toString(),
                        cardType = post[PaymentsTable.cardType],
                        timestamp = post[PaymentsTable.timestamp],
                    )
                }
            )
        }

        if (post != null) call.respond(post)
        else call.respond(
            HttpStatusCode.NotFound,
            "Post not found"
        )
    }
}

// PROTECTED ROUTES
private enum class PatchResult { Success, NotFound, Invalid, Conflict }
fun Route.postRoutes() {
    post("/posts") {
        val userId = call.currentUserId()
        val request = call.receive<PostPostRequest>()

        runCatching { ArticleType.valueOf(request.type.name) }.getOrNull() ?: return@post call.respond(
            HttpStatusCode.BadRequest,
            "Invalid article type: ${request.type}"
        )

        val postId = transaction {
            PostsTable.insertAndGetId {
                it[title] = request.title
                it[type] = request.type
                it[brand] = request.brand
                it[size] = request.size
                it[color] = request.color
                it[observations] = request.observations
                it[price] = BigDecimal(request.price)
                it[state] = PostState.AVAILABLE
                it[authorId] = userId
                it[timestamp] = System.currentTimeMillis()
            }
        }

        call.respond(
            HttpStatusCode.Created,
            PostPostResponse(postId.value.toString())
        )
    }

    put("/posts/{id}") {
        val userId = call.currentUserId()
        val postId = call.uuidParam("id") ?: return@put call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )
        val request = call.receive<PutPostRequest>()

        val updated = transaction {
            if (!isPostOwner(postId, userId)) return@transaction false
            PostsTable.update({ PostsTable.id eq postId }) {
                it[title] = request.title
                it[type] = request.type
                it[brand] = request.brand
                it[size] = request.size
                it[color] = request.color
                it[price] = BigDecimal(request.price)
                it[observations] = request.observations
            }
            true
        }

        if (updated) call.respond(HttpStatusCode.OK)
        else call.respond(
            HttpStatusCode.Forbidden,
            "Unauthorized action"
        )
    }

    patch("/posts/{id}") {
        val userId = call.currentUserId()
        val postId = call.uuidParam("id") ?: return@patch call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )
        val request = call.receive<PatchPostRequest>()
        val targetState = request.state ?: return@patch call.respond(HttpStatusCode.OK)

        val result = transaction {
            val post = PostsTable.selectAll().where {
                PostsTable.id eq postId
            }.singleOrNull() ?: return@transaction PatchResult.NotFound

            val currentState = post[PostsTable.state]
            val isOwner = isPostOwner(postId, userId)
            val lockedBy = post[PostsTable.lockedBy]?.value

            if (currentState == PostState.DELETED) return@transaction PatchResult.Invalid
            if (currentState == PostState.HIDDEN && !isOwner) return@transaction PatchResult.Invalid

            val allowed = when {
                isOwner && targetState == PostState.HIDDEN && currentState != PostState.HIDDEN -> true
                isOwner && targetState == PostState.DELETED -> true
                isOwner && targetState == PostState.AVAILABLE && currentState == PostState.HIDDEN -> true
                !isOwner && targetState == PostState.BUSY && currentState == PostState.AVAILABLE -> true
                !isOwner && targetState == PostState.SOLD && currentState == PostState.BUSY && lockedBy == userId -> true
                !isOwner && targetState == PostState.AVAILABLE && currentState == PostState.BUSY && lockedBy == userId -> true
                else -> false
            }
            if (!allowed) return@transaction PatchResult.Invalid

            val updated = PostsTable.update({
                (PostsTable.id eq postId) and
                (PostsTable.state eq currentState)
            }) {
                it[state] = targetState
                it[PostsTable.lockedBy] = if (targetState == PostState.BUSY) userId else null
            }
            if (updated > 0) PatchResult.Success else PatchResult.Conflict
        }

        when (result) {
            PatchResult.Success -> call.respond(HttpStatusCode.OK)
            PatchResult.NotFound -> call.respond(HttpStatusCode.NotFound, "Post not found")
            PatchResult.Invalid -> call.respond(HttpStatusCode.Forbidden, "Invalid state transition")
            PatchResult.Conflict -> call.respond(HttpStatusCode.Conflict, "Post state changed concurrently, try again")
        }
    }

    delete("/posts/{id}") {
        val userId = call.currentUserId()
        val postId = call.uuidParam("id") ?: return@delete call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )

        val deleted = transaction {
            if (!isPostOwner(postId, userId)) return@transaction false
            PostsTable.update({ PostsTable.id eq postId }) { it[state] = PostState.DELETED }
            true
        }

        if (deleted) call.respond(HttpStatusCode.OK)
        else call.respond(
            HttpStatusCode.Forbidden,
            "Unauthorized action"
        )
    }
}