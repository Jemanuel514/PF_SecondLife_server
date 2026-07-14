package domain.valuesSets

import kotlinx.serialization.Serializable

@Serializable
enum class ArticleType {
    SHIRT,
    PANTS,
    SHOES,
    ACCESSORY,
}