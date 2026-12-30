package com.example.salleuxtracker

import com.example.salleuxtracker.rest.SoundRoute
import com.example.salleuxtracker.rest.SoundSettings
import com.example.salleuxtracker.rest.soundRoute
import org.junit.Assert.assertEquals
import org.junit.Test

class RestSoundTest {
    private val phone = SoundSettings(null, headphones = true)
    private val file = SoundSettings("gong.mp3", headphones = true)

    @Test fun headphonesPlayOverTheMusic() {
        assertEquals(SoundRoute.HEADPHONES, soundRoute(allowed = true, plugged = true, phone))
        assertEquals(SoundRoute.HEADPHONES, soundRoute(allowed = true, plugged = true, file))
    }

    @Test fun withoutHeadphonesItIsANotification() {
        assertEquals(SoundRoute.SYSTEM, soundRoute(allowed = true, plugged = false, phone))
        assertEquals(SoundRoute.NOTIFICATION, soundRoute(allowed = true, plugged = false, file))
        assertEquals("réglage coupé", SoundRoute.SYSTEM, soundRoute(allowed = true, plugged = true, phone.copy(headphones = false)))
        assertEquals("réglage coupé", SoundRoute.NOTIFICATION, soundRoute(allowed = true, plugged = true, file.copy(headphones = false)))
    }

    @Test fun androidRingsWhenTheAppMayNotPlay() {
        assertEquals(SoundRoute.SYSTEM, soundRoute(allowed = false, plugged = true, file))
    }
}
