package com.animation.libelulart.data.project

import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LayerFilterPersistenceTest {

    private lateinit var repo: ProjectFileRepository

    @Before
    fun setUp() {
        repo = ProjectFileRepository(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun roundTrip_preservesFilter() {
        val project = AnimationProject(name = "FilterRoundTrip")
        val layer = project.scenes.first().blocks.first().frame.layers.first()
        layer.filter = LayerFilter(LayerFilterType.CONTRAST, 1.4f)
        val id = repo.generateProjectId()
        assertTrue(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertNotNull(loaded)
        val f = loaded!!.scenes.first().blocks.first().frame.layers.first().filter
        assertEquals(LayerFilterType.CONTRAST, f.type)
        assertEquals(1.4f, f.amount, 0.01f)
    }

    @Test
    fun legacy_missingFilterIsNone() {
        val project = AnimationProject(name = "NoFilter")
        val id = repo.generateProjectId()
        assertTrue(repo.saveProject(id, project))
        val loaded = repo.loadProject(id)
        assertEquals(LayerFilterType.NONE, loaded!!.scenes.first().blocks.first().frame.layers.first().filter.type)
    }
}
