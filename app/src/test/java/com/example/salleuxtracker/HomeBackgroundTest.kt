package com.example.salleuxtracker

import android.app.Application
import android.graphics.Bitmap
import com.example.salleuxtracker.data.catalogByName
import com.example.salleuxtracker.ui.ArtQueue
import com.example.salleuxtracker.ui.Sketch
import com.example.salleuxtracker.ui.backgroundArts
import com.example.salleuxtracker.ui.Spot
import com.example.salleuxtracker.ui.artPath
import com.example.salleuxtracker.ui.randomSpot
import com.example.salleuxtracker.ui.render
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeBackgroundTest {
    private fun art(slug: String) = File("src/main/assets/exercises/$slug.txt")

    private fun ink(image: Bitmap): Long {
        var sum = 0L
        for (y in 0 until image.height step 2) for (x in 0 until image.width step 2) sum += image.getPixel(x, y) ushr 24
        return sum
    }

    @Test
    fun sansHistoriqueLesDessinsParDefautExistent() {
        val arts = backgroundArts(emptyList())
        assertTrue(arts.size >= 4)
        arts.forEach { assertTrue(it, art(it).exists()) }
    }

    @Test
    fun leDessinApparaitPeuAPeuPuisEstComplet() {
        val path = artPath(art("bench-press").readText().trim(), 300)
        val whole = ink(render(path, 300))
        val sketch = Sketch(path, 300)
        assertEquals(0L, ink(sketch.image))
        val steps = (1..10).map { sketch.advance(it / 10f); ink(sketch.image) }
        assertEquals(steps.sorted(), steps)
        assertTrue("à mi-parcours : ${steps[4]} sur $whole", steps[4] in whole / 5..whole * 9 / 10)
        // Les bords adoucis, repassés plusieurs fois, peuvent être un peu plus denses.
        assertTrue("fini : ${steps.last()} sur $whole", steps.last() in whole..whole * 5 / 4)
    }

    @Test
    fun lesDessinsRestentDansLeCadreEtSEvitent() {
        val random = Random(7)
        var overlaps = 0
        repeat(300) {
            val spots = mutableListOf<Spot>()
            listOf(165f..205f, 85f..115f, 125f..155f).forEach { spots += randomSpot(it, 352f, 560f, spots, random) }
            spots.forEach { assertTrue("$it", it.x >= 0 && it.x + it.side <= 352f && it.y >= 0 && it.y + it.side <= 560f) }
            if (spots.any { a -> spots.any { b -> a !== b && a.gap(b) < -30f } }) overlaps++
        }
        assertTrue("gros chevauchements : $overlaps sur 300", overlaps < 30)
        val small = randomSpot(165f..205f, 100f, 60f, emptyList(), random)
        assertTrue("$small", small.x + small.side <= 100f && small.y + small.side <= 60f)
    }

    @Test
    fun jamaisDeuxDessinsDuMemeMuscle() {
        val muscles = catalogByName.values.associate { it.slug to it.muscle }
        val chest = listOf("bench-press", "dumbbell-bench-press", "incline-bench-press", "smith-machine-bench-press")
        listOf(chest, chest + "squat", backgroundArts(emptyList()), muscles.keys.toList()).forEach { arts ->
            val queue = ArtQueue(arts)
            val shown = mutableMapOf<Int, String>()
            repeat(500) {
                val place = it % 3
                shown[place] = queue.next(shown.filterKeys { p -> p != place }.values)
                assertEquals("$shown", shown.size, shown.values.map { slug -> muscles.getValue(slug) }.distinct().size)
            }
        }
    }
}
