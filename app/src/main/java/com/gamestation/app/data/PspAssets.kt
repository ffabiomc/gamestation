package com.gamestation.app.data

import android.content.Context
import java.io.File

object PspAssets {
    fun prepare(context: Context): File {
        val root = File(context.filesDir, "psp-system")
        val complete = File(root, ".assets-016")
        if (complete.isFile) return root
        val manager = context.assets
        check(manager.list("PPSSPP").orEmpty().isNotEmpty()) { "Arquivos do PPSSPP ausentes" }

        fun copy(path: String, target: File) {
            val children = manager.list(path).orEmpty()
            if (children.isEmpty()) {
                manager.open(path).use { input -> target.outputStream().use { input.copyTo(it) } }
            } else {
                check(target.isDirectory || target.mkdirs())
                for (child in children) copy("$path/$child", File(target, child))
            }
        }

        copy("PPSSPP", File(root, "PPSSPP"))
        complete.writeText("1")
        return root
    }
}
