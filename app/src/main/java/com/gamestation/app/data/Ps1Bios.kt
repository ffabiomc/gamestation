package com.gamestation.app.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest

/** Firmware files are supplied by the user and stored separately from games and saves. */
class Ps1Bios(private val context: Context) {
    private val root = File(context.filesDir, "ps1-system")
    private val preferences = context.getSharedPreferences("ps1-system", Context.MODE_PRIVATE)

    val activeName: String?
        get() = preferences.getString("bios", null)?.takeIf {
            it in knownImages.values && File(File(root, it), it).isFile
        }

    fun directory(): File {
        val directory = File(root, activeName ?: "emulated")
        check(directory.isDirectory || directory.mkdirs())
        return directory
    }

    fun importImage(uri: Uri): String? {
        val bytes = ByteArray(512 * 1024)
        val input = context.contentResolver.openInputStream(uri) ?: return null
        try {
            DataInputStream(input).use {
                it.readFully(bytes)
                if (it.read() != -1) return null
            }
        } catch (_: java.io.EOFException) {
            return null
        }
        val hash = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
        val name = knownImages[hash] ?: return null
        val directory = File(root, name)
        check(directory.isDirectory || directory.mkdirs())
        val file = AtomicFile(File(directory, name))
        val output = file.startWrite()
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        preferences.edit().putString("bios", name).apply()
        return name
    }

    fun useEmulated() {
        preferences.edit().remove("bios").apply()
    }

    private companion object {
        val knownImages = mapOf(
            "6e3735ff4c7dc899ee98981385f6f3d0" to "scph101.bin",
            "1e68c231d0896b7eadcad1d7d8e76129" to "scph7001.bin",
            "490f666e1afb15b7362b406ed1cea246" to "scph5501.bin",
            "924e392ed05558ffdb115408c263dccf" to "scph1001.bin",
            "8dd7d5296a650fac7319bce665a6a53c" to "scph5500.bin",
            "32736f17079d0b2b7024407c39bd3050" to "scph5502.bin"
        )
    }
}
