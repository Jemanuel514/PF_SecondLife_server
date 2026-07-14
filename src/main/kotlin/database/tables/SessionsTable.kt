package database.tables

import org.jetbrains.exposed.dao.id.UUIDTable

object SessionsTable : UUIDTable("sessions") {
    val userId = reference("user_id", UsersTable)
    val token = varchar("token", 512).uniqueIndex()
    val revoked = bool("revoked").default(false)
}