package routes

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import database.tables.*
import domain.valuesSets.PostState
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.util.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction
import org.mindrot.jbcrypt.BCrypt
import application.configs.JWT_AUDIENCE
import application.configs.JWT_ISSUER
import application.configs.JWT_SECRET
import domain.models.GetPaymentResponse
import domain.models.GetPostResponse
import domain.models.GetUserResponse
import domain.models.PostLoginRequest
import domain.models.PostLoginResponse
import domain.models.PostRegisterRequest
import domain.models.PostRegisterResponse

// PUBLIC ROUTES
fun Route.publicUserRoutes() {
    post("/register") {
        val request = call.receive<PostRegisterRequest>()

        val alreadyExists = transaction {
            UsersTable.selectAll().where {
                (UsersTable.username eq request.username) or
                (UsersTable.email eq request.email)
            }.any()
        }
        if (alreadyExists) {
            return@post call.respond(
                HttpStatusCode.Conflict,
                "Username or email already exists"
            )
        }

        val hash = BCrypt.hashpw(request.password, BCrypt.gensalt())
        val newUserId = transaction {
            UsersTable.insertAndGetId {
                it[username] = request.username
                it[email] = request.email
                it[passwordHash] = hash
            }
        }

        call.respond(
            HttpStatusCode.Created,
            PostRegisterResponse(
                id = newUserId.value.toString(),
                active = true
            )
        )
    }

    post("/login") {
        val request = call.receive<PostLoginRequest>()

        val user = transaction {
            UsersTable.selectAll().where {
                UsersTable.username eq request.username
            }.singleOrNull()
        }

        if (user == null || !BCrypt.checkpw(request.password, user[UsersTable.passwordHash])) {
            return@post call.respond(
                HttpStatusCode.Unauthorized,
                "Invalid credentials"
            )
        }

        if (!user[UsersTable.active]) {
            return@post call.respond(
                HttpStatusCode.Forbidden,
                "Account deactivated"
            )
        }

        val userId = user[UsersTable.id].value
        val expiresAt = System.currentTimeMillis() + 15 * 60 * 1000 // 15min
        val token = JWT.create()
            .withAudience(JWT_AUDIENCE)
            .withIssuer(JWT_ISSUER)
            .withClaim("userId", userId.toString())
            .withClaim("username", user[UsersTable.username])
            .withExpiresAt(Date(expiresAt))
            .sign(Algorithm.HMAC256(JWT_SECRET))

        transaction {
            SessionsTable.insert {
                it[SessionsTable.userId] = userId
                it[SessionsTable.token] = token
                it[revoked] = false
            }
        }

        call.respond(
            PostLoginResponse(
                id = user[UsersTable.id].value.toString(),
                token = token,
            )
        )
    }

    get("/users/{id}") {
        val userId = call.uuidParam("id") ?: return@get call.respond(
            HttpStatusCode.BadRequest,
            "Invalid user ID"
        )

        val user = transaction {
            val user = UsersTable.selectAll().where {
                (UsersTable.id eq userId)
            }.singleOrNull() ?: return@transaction null

            GetUserResponse(
                id = user[UsersTable.id].value.toString(),
                username = user[UsersTable.username],
                email = user[UsersTable.email],
                active = user[UsersTable.active]
            )
        }

        if (user != null) call.respond(user)
        else call.respond(
            HttpStatusCode.NotFound,
            "User not found"
        )
    }
}

// PROTECTED ROUTES
fun Route.userRoutes() {
    post("/logout") {
        val rawToken = call.request.headers["Authorization"]?.removePrefix("Bearer ")?.trim()

        if (rawToken != null) {
            transaction {
                SessionsTable.update({ SessionsTable.token eq rawToken }) { it[revoked] = true }
            }
        }

        call.respond(HttpStatusCode.NoContent)
    }

    get("/users/{id}/posts") {
        val userId = call.uuidParam("id") ?: return@get call.respond(
            HttpStatusCode.BadRequest,
            "Invalid user ID"
        )

        val posts = transaction {
            PostsTable
                .join(PaymentsTable, JoinType.LEFT, onColumn = PostsTable.id, otherColumn = PaymentsTable.postId)
                .join(UsersTable, JoinType.LEFT, onColumn = PostsTable.authorId, otherColumn = UsersTable.id)
                .selectAll().where {
                    (PostsTable.authorId eq userId) and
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
}