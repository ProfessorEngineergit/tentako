package io.github.professorengineergit.tentako.features.repos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssetKindsTest {
    @Test fun endings() {
        assertEquals("apk", AssetKinds.kind("app-arm64-v8a-1.2.3.APK"))
        assertEquals("tar.gz", AssetKinds.kind("tool_1.0_linux.tar.gz"))
        assertEquals("appimage", AssetKinds.kind("Tool-1.0.AppImage"))
        assertEquals("7z", AssetKinds.kind("a.7z"))
        assertNull(AssetKinds.kind("tool-linux-1.2.3"))
        assertNull(AssetKinds.kind("checksums"))
    }

    @Test fun onlyForManyOfDifferentKinds() {
        assertEquals(emptyList<Any>(), AssetKinds.of(listOf("a.apk", "b.zip")))
        assertEquals(emptyList<Any>(), AssetKinds.of(List(20) { "a$it.apk" }))
        assertEquals(listOf("apk" to 6, "exe" to 2, "zip" to 2), AssetKinds.of(List(6) { "a$it.apk" } + List(2) { "b$it.zip" } + List(2) { "c$it.exe" } + "none"))
    }
}
