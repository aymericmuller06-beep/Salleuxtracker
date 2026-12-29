package com.example.salleuxtracker

import com.example.salleuxtracker.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CatalogTest {
    @Test fun everyExerciseIsUniqueAndIllustrated() {
        assertEquals(310, catalog.size)
        assertEquals(catalog.size, catalog.distinctBy { it.name }.size)
        assertEquals(catalog.map { "${it.slug}.txt" }.toSet(), File("src/main/assets/exercises").list()!!.toSet())
        assertEquals("un nom corrigé mène à un exercice existant", emptyList<String>(), renamed.filter { (old, new) -> new !in catalogByName || old in catalogByName }.keys.toList())
        catalog.forEach {
            assertTrue(it.name, it.muscle in muscles && it.equipment in equipments)
            assertTrue(it.slug, File("src/main/assets/exercises/${it.slug}.txt").readText().startsWith("m", ignoreCase = true))
        }
    }
}
