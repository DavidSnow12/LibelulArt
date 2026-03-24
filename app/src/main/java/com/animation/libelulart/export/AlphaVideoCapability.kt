package com.animation.libelulart.export

sealed interface AlphaVideoCapability {
    data object Unknown : AlphaVideoCapability

    data object Checking : AlphaVideoCapability

    data class Supported(
        val codecName: String,
        val colorFormat: Int
    ) : AlphaVideoCapability

    data class Unsupported(
        val reason: String
    ) : AlphaVideoCapability
}
