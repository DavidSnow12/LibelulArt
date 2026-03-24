package com.animation.libelulart.data.brush

data class ImportResult(
    val imported: Int = 0,
    val renamed: Int = 0,
    val skipped: Int = 0,
    val errors: List<String> = emptyList()
) {
    val hasErrors: Boolean
        get() = errors.isNotEmpty()
}
