package application

import database.initializeDatabase
import io.ktor.server.auth.authenticate
import io.ktor.server.engine.*
import io.ktor.server.http.content.staticFiles
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import java.io.File
import application.configs.configureSecurity
import application.configs.configureSerialization
import application.configs.configureStatusPages
import routes.userRoutes
import routes.paymentRoutes
import routes.postRoutes
import routes.publicUserRoutes
import routes.publicPostRoutes
import routes.uploadRoutes

fun main() {
    initializeDatabase()

    embeddedServer(Netty, port = 8081, host = "0.0.0.0") {
        configureSerialization()
        configureStatusPages()
        configureSecurity()

        routing {
            publicUserRoutes()
            publicPostRoutes()
            staticFiles("/uploads", File("uploads"))

            authenticate("auth-jwt") {
                userRoutes()
                postRoutes()
                uploadRoutes()
                paymentRoutes()
            }
        }
    }.start(wait = true)
}