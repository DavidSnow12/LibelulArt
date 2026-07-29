package com.animation.libelulart.ui.dnd

import org.junit.Assert.assertEquals
import org.junit.Test

class FileDropClassifierTest {

    @Test
    fun classifiesProjectPackages() {
        assertEquals(
            DroppedFileKind.PROJECT_PACKAGE,
            FileDropClassifier.classify(null, "dream.libelulart")
        )
        assertEquals(
            DroppedFileKind.PROJECT_PACKAGE,
            FileDropClassifier.classify("application/zip", "backup.zip")
        )
    }

    @Test
    fun classifiesImagesAudioFonts() {
        assertEquals(DroppedFileKind.IMAGE, FileDropClassifier.classify("image/png", "a.png"))
        assertEquals(DroppedFileKind.IMAGE, FileDropClassifier.classify(null, "ref.JPEG"))
        assertEquals(DroppedFileKind.AUDIO, FileDropClassifier.classify("audio/mpeg", "track.mp3"))
        assertEquals(DroppedFileKind.AUDIO, FileDropClassifier.classify(null, "fx.wav"))
        assertEquals(DroppedFileKind.FONT, FileDropClassifier.classify(null, "Title.ttf"))
        assertEquals(DroppedFileKind.FONT, FileDropClassifier.classify("font/otf", "Body.otf"))
    }

    @Test
    fun unknownWhenNoMatch() {
        assertEquals(DroppedFileKind.UNKNOWN, FileDropClassifier.classify("text/plain", "notes.txt"))
    }
}
