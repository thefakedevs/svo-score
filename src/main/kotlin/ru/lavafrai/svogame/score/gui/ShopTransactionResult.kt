package ru.lavafrai.svogame.score.gui

enum class ShopTransactionResult(val id: Int) {
    SUCCESS(1),
    NOT_ENOUGH_MONEY(2),
    NO_SPACE(3),
    PERMISSION_DENIED(4);

    companion object {
        fun fromId(id: Int): ShopTransactionResult? {
            return ShopTransactionResult.entries.find { it.id == id }
        }
    }
}

