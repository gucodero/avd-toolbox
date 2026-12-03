package com.gucodero.avdtoolbox.app

import com.gucodero.avdtoolbox.core.RunState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlin.test.Test
import kotlin.test.assertEquals

/** Inicia un AVD real sin ventana, espera a que arranque y lo detiene. Solo con -Pemulator=<id>. */
class EmulatorCycleTest {
    @Test
    fun ciclo() = runBlocking(kotlinx.coroutines.Dispatchers.Swing) {
        val id = System.getProperty("emulator") ?: return@runBlocking
        val store = AvdStore()
        delay(3_000)
        val avd = store.avds.first { it.id == id }
        val seen = mutableListOf<RunState>()
        fun note() { val s = store.state(avd); if (seen.lastOrNull() != s) { seen += s; println("CYCLE ${System.currentTimeMillis() / 1000 % 1000}s $s ${store.running[id]}") } }
        store.start(avd, LaunchMode.HEADLESS)
        repeat(240) { note(); if (store.state(avd) == RunState.RUNNING) return@repeat; delay(500) }
        note()
        assertEquals(RunState.RUNNING, store.state(avd))
        store.stop(avd)
        repeat(120) { note(); if (store.state(avd) == RunState.STOPPED) return@repeat; delay(500) }
        note()
        assertEquals(RunState.STOPPED, store.state(avd))
        println("CYCLE banner=${store.banner}")
    }
}
