package com.animation.libelulart.export

data class ExportResult(
    val success: Boolean,
    val outputPath: String? = null,
    val errorMessage: String? = null
)

enum class ExportFormat {
    PNG_SEQUENCE,
    MP4_H264,
    GIF
}

data class ExportRequest(
    val format: ExportFormat,
    val projectName: String,
    val fps: Int,
    val width: Int,
    val height: Int
)
