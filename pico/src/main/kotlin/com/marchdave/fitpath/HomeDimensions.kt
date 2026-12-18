package com.marchdave.fitpath

internal enum class HomeField(val label: String, val range: IntRange) {
    DOOR("Door width", 60..150),
    HEIGHT("Door height", 170..250),
    ENTRY("Entry hall", 80..200),
    EXIT("Exit hall", 80..200),
    CEILING("Ceiling height", 190..350)
}

/** Clear openings, in whole centimetres. Never silently change a second field. */
internal data class HomeDimensions(
    val door: Int = 90,
    val doorHeight: Int = 210,
    val entry: Int = 115,
    val exit: Int = 115,
    val ceiling: Int = 260
) {
    operator fun get(field: HomeField): Int = when (field) {
        HomeField.DOOR -> door
        HomeField.HEIGHT -> doorHeight
        HomeField.ENTRY -> entry
        HomeField.EXIT -> exit
        HomeField.CEILING -> ceiling
    }

    fun with(field: HomeField, value: Int): HomeDimensions {
        require(value in field.range)
        return when (field) {
            HomeField.DOOR -> copy(door = value)
            HomeField.HEIGHT -> copy(doorHeight = value)
            HomeField.ENTRY -> copy(entry = value)
            HomeField.EXIT -> copy(exit = value)
            HomeField.CEILING -> copy(ceiling = value)
        }
    }

    val problem: String? get() = when {
        HomeField.entries.any { this[it] !in it.range } -> "Check the allowed dimensions."
        door > entry -> "Door width must fit the entry hall."
        doorHeight + 10 > ceiling -> "Allow 10 cm above the door frame."
        else -> null
    }

    fun encode() = listOf(door, doorHeight, entry, exit, ceiling).joinToString(",")

    companion object {
        fun decode(text: String?): HomeDimensions {
            val values = text?.split(',')?.map { it.toIntOrNull() ?: return HomeDimensions() }
            if (values?.size != 5) return HomeDimensions()
            val plan = HomeDimensions(values[0], values[1], values[2], values[3], values[4])
            return if (plan.problem == null) plan else HomeDimensions()
        }
    }
}
