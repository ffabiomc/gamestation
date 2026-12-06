package com.gamestation.app.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveBackupTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun backupRoundTripPreservesOtherSaves() {
        val source = temp.newFolder()
        val restored = temp.newFolder()
        val path = "saves-ps1/partida.srm"
        write(source, path, "save novo")
        write(restored, path, "save antigo")
        write(restored, "estados/Mario.auto", "outra partida")
        val archived = ByteArrayOutputStream()
        assertEquals(1, SaveBackup(source, temp.root).export(archived))
        assertEquals(1, SaveBackup(restored, temp.root).restore(archived.toByteArray().inputStream()))
        assertEquals("save novo", File(restored, path).readText())
        assertEquals("outra partida", File(restored, "estados/Mario.auto").readText())
    }

    @Test
    fun rejectsTraversalBeforeEditingExistingSaves() {
        val restored = temp.newFolder()
        write(restored, "saves/old.srm", "original")
        val archived = ByteArrayOutputStream()
        ZipOutputStream(archived).use { zip ->
            for (path in listOf("saves/old.srm", "saves/../../fora")) {
                zip.putNextEntry(ZipEntry(path))
                zip.write("overwritten".encodeToByteArray())
                zip.closeEntry()
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SaveBackup(restored, temp.root).restore(archived.toByteArray().inputStream())
        }
        assertEquals("original", File(restored, "saves/old.srm").readText())
        assertFalse(File(restored.parentFile, "fora").exists())
    }

    private fun write(root: File, path: String, content: String) {
        val file = File(root, path)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }
}
