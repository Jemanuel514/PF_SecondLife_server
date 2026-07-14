package routes

import database.*
import database.tables.PostsTable
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.util.cio.*
import io.ktor.utils.io.*
import java.io.File
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update

private val UPLOADS_ROOT = File("uploads")
private val ALLOWED_EXTENSIONS = setOf("png", "jpg", "jpeg")

// PROTECTED ROUTES
fun Route.uploadRoutes() {
    post("/uploads/thumbnails/{postId}") {
        val userId = call.currentUserId()
        val postId = call.uuidParam("postId") ?: return@post call.respond(
            HttpStatusCode.BadRequest,
            "Invalid post ID"
        )

        if (!transaction{ isPostOwner(postId, userId) }) return@post call.respond(
            HttpStatusCode.Forbidden,
            "Unauthorized action"
        )

        val thumbnailDirectory = File(UPLOADS_ROOT, "thumbnails").apply { mkdirs() }
        thumbnailDirectory.listFiles { file ->
            file.nameWithoutExtension == postId.toString()
        }?.forEach { it.delete() }

        var thumbnailPath: String? = null
        call.receiveMultipart().forEachPart { part ->
            if (part is PartData.FileItem && part.name == "thumbnail") {
                val extension = part.originalFileName?.substringAfterLast('.', "")?.lowercase()
                if (extension in ALLOWED_EXTENSIONS) {
                    val file = File(thumbnailDirectory, "$postId.$extension")
                    part.provider().copyAndClose(file.writeChannel())
                    thumbnailPath = "uploads/thumbnails/$postId.$extension"
                }
            }
            part.release()
        }

        if (thumbnailPath == null) return@post call.respond(
            HttpStatusCode.BadRequest,
            "Missing thumbnail image"
        )

        transaction {
            PostsTable.update({ PostsTable.id eq postId }) {
                it[PostsTable.thumbnailPath] = thumbnailPath
            }
        }

        call.respond(HttpStatusCode.Created)
    }
}