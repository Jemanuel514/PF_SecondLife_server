package database.tables

import domain.valuesSets.ArticleType
import domain.valuesSets.PostState
import org.jetbrains.exposed.dao.id.UUIDTable

object PostsTable : UUIDTable("posts") {
    val title = varchar("title", 255)
    val type = enumerationByName("type", 20, ArticleType::class)
    val brand = varchar("brand", 20)
    val size = varchar("size", 10)
    val color = varchar("color", 20)
    val observations = text("observations").nullable()
    val price = decimal("price", precision=10, scale=2)
    val thumbnailPath = varchar("thumbnail_path", 255).nullable()
    val state = enumerationByName("state", 20, PostState::class)
    val lockedBy = reference("locked_by", UsersTable).nullable()
    val authorId = reference("author_id", UsersTable)
    val timestamp = long("timestamp")
}