package com.example.salleuxtracker

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.salleuxtracker.data.Exercise
import com.example.salleuxtracker.data.WorkoutFull
import com.example.salleuxtracker.ui.SHARE_HEIGHT
import com.example.salleuxtracker.ui.SHARE_WIDTH
import com.example.salleuxtracker.ui.ShareCard
import com.example.salleuxtracker.ui.theme.SalleuxTrackerTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Dessine l'image de partage dans build/partage, pour la regarder sans téléphone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "fr-w360dp-h640dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareCardTest {
    private fun draw(name: String, workout: WorkoutFull): Bitmap {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { SalleuxTrackerTheme { ShareCard(workout) } }
        ShadowLooper.idleMainLooper()
        val view = activity.findViewById<View>(android.R.id.content)
        view.measure(View.MeasureSpec.makeMeasureSpec(SHARE_WIDTH, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(SHARE_HEIGHT, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, SHARE_WIDTH, SHARE_HEIGHT)
        val image = Bitmap.createBitmap(SHARE_WIDTH, SHARE_HEIGHT, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        File("build/partage").mkdirs()
        File("build/partage/$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    private fun Bitmap.count(color: Int): Int {
        val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        return pixels.count { it == color }
    }

    private val gold = 0xFFFFD23F.toInt()
    private val start = 1_798_650_000_000

    @Test
    fun lesRecordsSontSurLImage() {
        val names = listOf("Développé couché" to "Pectoraux", "Développé couché incliné haltères" to "Pectoraux", "Élévations latérales haltères" to "Épaules", "Extension triceps corde" to "Triceps", "Rowing barre" to "Dos")
        val w = workout(1, start, *names.mapIndexed { i, (n, m) -> Exercise(i + 1L, n, m, "Barre") to List(4) { set(it, 80.0 - i * 10, 10, pr = it == 3) } }.toTypedArray())
        val image = draw("records", w.copy(workout = w.workout.copy(name = "Haut du corps, pectoraux et épaules lourd")))
        assertTrue("couronne dessinée", image.count(gold) > 200)
    }

    @Test
    fun sansRecordNiCouronne() {
        val image = draw("sans-record", workout(1, start, bench to listOf(set(0, 60.0, 8), set(1, 60.0, 8))))
        assertTrue(image.count(gold) == 0)
        assertTrue("silhouette dessinée", image.count(0xFF9CC25A.toInt()) > 1000)
    }
}
