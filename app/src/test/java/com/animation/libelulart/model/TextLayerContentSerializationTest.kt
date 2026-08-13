package com.animation.libelulart.model

import android.graphics.Color
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.project.ProjectFileRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TextLayerContentSerializationTest {

    private lateinit var repo: ProjectFileRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        repo = ProjectFileRepository(context)
    }

    @Test
    fun roundTrip_preservesTextContentFields() {
        val content = TextLayerContent(
            text = "¡Hola LibelulArt!",
            fontFamily = "serif",
            fontPathRelativeToProject = "fonts/custom.ttf",
            fontStyle = Typeface.BOLD,
            sizeSp = 64f,
            color = Color.RED,
            align = TextAlignMode.CENTER,
            backgroundBubble = BubbleShape.SPEECH,
            bubbleColor = Color.WHITE,
            bubbleStrokeColor = Color.BLACK,
            bubbleStrokeWidth = 6f,
            bubblePadding = 20f,
            tailAnchor = BubbleTailAnchor(0.25f, 1f),
            maxLines = 3,
            scaleX = 1.5f,
            scaleY = 0.8f,
            rotationDeg = 33f
        )
        val project = AnimationProject(name = "TextRoundTrip")
        val layer = project.scenes.first().blocks.first().frame.layers.first()
        layer.name = "Texto"
        layer.textContent = content

        val id = repo.generateProjectId()
        assert(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertNotNull(loaded)
        val loadedLayer = loaded!!.scenes.first().blocks.first().frame.layers.first()
        val round = loadedLayer.textContent
        assertNotNull(round)
        assertEquals(content.text, round!!.text)
        assertEquals(content.fontFamily, round.fontFamily)
        assertEquals(content.fontPathRelativeToProject, round.fontPathRelativeToProject)
        assertEquals(content.fontStyle, round.fontStyle)
        assertEquals(content.sizeSp, round.sizeSp, 0.01f)
        assertEquals(content.color, round.color)
        assertEquals(content.align, round.align)
        assertEquals(content.backgroundBubble, round.backgroundBubble)
        assertEquals(content.bubbleColor, round.bubbleColor)
        assertEquals(content.bubbleStrokeColor, round.bubbleStrokeColor)
        assertEquals(content.bubbleStrokeWidth, round.bubbleStrokeWidth, 0.01f)
        assertEquals(content.bubblePadding, round.bubblePadding, 0.01f)
        assertEquals(content.tailAnchor.xRatio, round.tailAnchor.xRatio, 0.01f)
        assertEquals(content.tailAnchor.yRatio, round.tailAnchor.yRatio, 0.01f)
        assertEquals(content.maxLines, round.maxLines)
        assertEquals(content.scaleX, round.scaleX, 0.01f)
        assertEquals(content.scaleY, round.scaleY, 0.01f)
        assertEquals(content.rotationDeg, round.rotationDeg, 0.01f)
    }

    @Test
    fun roundTrip_nullTextContentStaysNull() {
        val project = AnimationProject(name = "NoText")
        val id = repo.generateProjectId()
        assert(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertNotNull(loaded)
        val layer = loaded!!.scenes.first().blocks.first().frame.layers.first()
        assertNull(layer.textContent)
    }

    @Test
    fun deepCopy_preservesTextContent() {
        val layer = Layer(
            name = "T",
            textContent = TextLayerContent(text = "Copy me", backgroundBubble = BubbleShape.THOUGHT)
        )
        val copy = layer.deepCopy()
        assertEquals("Copy me", copy.textContent?.text)
        assertEquals(BubbleShape.THOUGHT, copy.textContent?.backgroundBubble)
        assertEquals(layer.id, copy.id)
    }
}
