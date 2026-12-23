package io.github.pwpp08.notes

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class RepeatedTest(private val round: Int) : InkTest() {
    companion object {
        @JvmStatic @Parameterized.Parameters fun rounds() = List(8) { arrayOf<Any>(it) }
    }
}
