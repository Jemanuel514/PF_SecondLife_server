package domain.valuesSets

import kotlinx.serialization.Serializable

@Serializable
enum class CardType {
    VISA,
    MASTERCARD,
    AMERICANEXPRESS,
}