package io.github.gativrek.momenta.pc

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import io.github.gativrek.momenta.ui.theme.ThemeSpec
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes the Windows icon from the logo. Only runs when asked (see build.gradle.kts). */
class IconFile {
    @Test
    fun draw() {
        val target = System.getProperty("momenta.icon")
        assumeTrue(target != null)
        val pictures =
            listOf(16, 24, 32, 48, 64, 128, 256).map { px ->
                val scene =
                    ImageComposeScene(px, px, Density(1f)) {
                        Image(LogoPainter(ThemeSpec.Default), null, Modifier.fillMaxSize())
                    }
                px to
                    scene
                        .render()
                        .encodeToData()!!
                        .bytes
                        .also { scene.close() }
            }
        // An .ico is a small table followed by the pictures, which may be PNGs.
        val head = 6 + 16 * pictures.size
        val file = ByteBuffer.allocate(head + pictures.sumOf { it.second.size }).order(ByteOrder.LITTLE_ENDIAN)
        file.putShort(0).putShort(1).putShort(pictures.size.toShort())
        var at = head
        pictures.forEach { (px, png) ->
            // 256 is written as 0.
            file
                .put(px.toByte())
                .put(px.toByte())
                .putShort(0)
                .putShort(1)
                .putShort(32)
                .putInt(png.size)
                .putInt(at)
            at += png.size
        }
        pictures.forEach { file.put(it.second) }
        File(target).writeBytes(file.array())
    }
}
