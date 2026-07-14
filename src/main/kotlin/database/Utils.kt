package database

import database.tables.*
import java.util.UUID
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll

fun isPostOwner(postId: UUID, userId: UUID): Boolean {
    return PostsTable.selectAll().where {
        (PostsTable.id eq postId) and
        (PostsTable.authorId eq userId)
    }.any()
}