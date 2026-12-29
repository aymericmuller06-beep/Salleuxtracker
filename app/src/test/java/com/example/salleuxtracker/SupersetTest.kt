package com.example.salleuxtracker

import com.example.salleuxtracker.data.*
import org.junit.Assert.assertEquals
import org.junit.Test

class SupersetTest {
    @Test fun replacingInARoutine() {
        val warmUp = Exercise(9, WARM_UP, "Cardio", "Autre")
        val old = ExerciseDraft(bench.id, 150, "Prise large", listOf(SetDraft(SetType.WARMUP, 40.0, 12), SetDraft(SetType.NORMAL, 80.0, 8)), superset = 2)
        assertEquals(
            ExerciseDraft(curl.id, 150, "", listOf(SetDraft(SetType.WARMUP, null, 12), SetDraft(SetType.NORMAL, null, 8)), superset = 2),
            old.replacedBy(curl, bench),
        )
        assertEquals(ExerciseDraft(9, 150, "", listOf(SetDraft(SetType.NORMAL, null, null))), old.replacedBy(warmUp, bench))
    }

    @Test fun cardioHasNoKilos() {
        val all = catalog.associate { it.name to Exercise(1, it.name, it.muscle, it.equipment) }
        assertEquals("20 min · pente 5,5 %", all["Course sur tapis"].formatSet(5.5, 20))
        assertEquals("20 min · niveau 8", all["Vélo d'appartement"].formatSet(8.0, 20))
        assertEquals("30 s", all["Corde à sauter"].formatSet(10.0, 30))
        assertEquals("80 kg × 8", all["Développé couché"].formatSet(80.0, 8))
        assertEquals("10 kg · 45 s", all["Planche"].formatSet(10.0, 45))
    }

    private fun list(vararg groups: Int) = groups.mapIndexed { i, g -> ExerciseDraft(i + 1L, superset = g, restSeconds = 60 + i) }
    private fun List<ExerciseDraft>.ids() = blocks { it.superset }.joinToString(" ") { b -> b.joinToString("+") { "${it.exerciseId}" } }

    @Test fun linkMoveUnlink() {
        val list = list(0, 0, 0, 0)
        assertEquals("1+3 2 4", list.link(0, 2).ids())
        assertEquals("un seul repos, celui du premier", listOf(60, 60), list.link(0, 2).take(2).map { it.restSeconds })
        assertEquals("vers le haut", "2 4+1 3", list.link(3, 0).moveBlock(3, -1).ids())
        assertEquals("troisième exercice", "1+3+4 2", list.link(0, 2).link(0, 3).ids())
        assertEquals("1 3 2 4", list.link(0, 2).unlink(1).ids())
        assertEquals("deux supersets côte à côte", "1+2 3+4", list.link(0, 1).link(2, 3).ids())
        assertEquals("3+4 1+2", list.link(0, 1).link(2, 3).moveBlock(1, 1).ids())
    }

    @Test fun edges() {
        val list = list(0, 5, 5)
        assertEquals(list, list.moveBlock(0, -1))
        assertEquals(list, list.moveBlock(2, 1))
        assertEquals("déjà ensemble", list, list.link(1, 2))
        assertEquals("un numéro resté seul ne lie rien", "1 2", list.dropLast(1).ids())
    }
}
