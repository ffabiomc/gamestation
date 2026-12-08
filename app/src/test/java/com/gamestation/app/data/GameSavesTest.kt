package com.gamestation.app.data

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameSavesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun resumesNewestCheckpointAndPreservesItWhenSerializationIsEmpty() {
        val saves = GameSaves(temp.root, GameConsole.SNES, "partida")
        saves.prepare()
        saves.write(saves.automatic, byteArrayOf(1))
        saves.write(saves.manual, byteArrayOf(2))
        check(saves.automatic.setLastModified(1_700_000_000_000))
        check(saves.manual.setLastModified(1_700_000_002_000))
        assertThrows(IOException::class.java) { saves.write(saves.manual, byteArrayOf()) }
        assertEquals(listOf(saves.manual, saves.automatic), saves.checkpoints)
        assertEquals(2, saves.manual.readBytes().single().toInt())
    }
}
