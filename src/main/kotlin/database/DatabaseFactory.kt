package database

import database.tables.*
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction
import org.mindrot.jbcrypt.BCrypt

fun initializeDatabase() {
    Database.connect("jdbc:sqlite:app.db", driver = "org.sqlite.JDBC")
    transaction {
        SchemaUtils.create(UsersTable, SessionsTable, PostsTable, PaymentsTable)

        if (UsersTable.selectAll().where { UsersTable.username eq "admin" }.empty()) {
            val hash = BCrypt.hashpw("1234", BCrypt.gensalt())
            UsersTable.insert {
                it[username] = "admin"
                it[email] = "admin@gmail.com"
                it[passwordHash] = hash
            }
        }
    }
}