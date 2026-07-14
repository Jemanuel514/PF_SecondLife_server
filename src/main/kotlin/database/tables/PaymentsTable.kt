package database.tables

import domain.valuesSets.CardType
import org.jetbrains.exposed.dao.id.UUIDTable

object PaymentsTable : UUIDTable("payments") {
    val buyerId = reference("buyer_id", UsersTable)
    val postId = reference("post_id", PostsTable)
    val cardType = enumerationByName("card_type", 20, CardType::class)
    val timestamp = long("timestamp")
}