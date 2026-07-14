package application.configs

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import database.tables.SessionsTable
import database.tables.UsersTable
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.response.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction

// environment variables in production
const val JWT_SECRET = "SAMPLE_SECRET_123"
const val JWT_ISSUER = "SERVER"
const val JWT_AUDIENCE = "CLIENT"

fun Application.configureSecurity() {
    install(Authentication) {
        jwt("auth-jwt") {
            realm = "API Access"
            verifier(
                JWT.require(Algorithm.HMAC256(JWT_SECRET))
                    .withAudience(JWT_AUDIENCE)
                    .withIssuer(JWT_ISSUER)
                    .build()
            )
            validate { credential ->
                val userId = credential.payload.getClaim("userId").asString()
                if (userId.isNullOrEmpty()) return@validate null

                val rawToken = request.headers["Authorization"]?.removePrefix("Bearer ")?.trim()
                    ?: return@validate null

                val validSession = transaction {
                    (SessionsTable innerJoin UsersTable)
                        .selectAll().where {
                            (SessionsTable.token eq rawToken) and
                            (SessionsTable.revoked eq false) and
                            (UsersTable.active eq true)
                    }.any()
                }

                if (validSession) JWTPrincipal(credential.payload) else null
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, "Invalid/Expired token or closed session")
            }
        }
    }
}