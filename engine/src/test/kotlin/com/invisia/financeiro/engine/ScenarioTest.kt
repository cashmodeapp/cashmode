package com.invisia.financeiro.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Cada arquivo em cenarios/ é uma pessoa fictícia com valores calculados à mão. */
@RunWith(Parameterized::class)
class ScenarioTest(private val name: String, private val file: File) {
    @Test fun `bate com o calculado a mao`() {
        val scenario = Scenario(file.readText())
        assertTrue("$name não confere nada", scenario.checks > 0)
        assertEquals("", scenario.failures.joinToString("\n"))
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{0}")
        fun files() = File("../cenarios").listFiles { f -> f.extension == "txt" }!!.sorted().map { arrayOf(it.nameWithoutExtension, it) }
    }
}
