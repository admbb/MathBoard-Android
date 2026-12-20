package com.mathboard.nativeapp.ui.gemini

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CourseDeckTest {
    @get:Rule val folder = TemporaryFolder()

    private fun archive(vararg paths: String) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            paths.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(it.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()

    @Test fun isolatedPackagesAndHistoryFallback() {
        val packages = CoursePackages(folder.root)
        val a = packages.install(archive("dist/index.html", "dist/assets/app.mjs"), "demo.zip")
        val b = packages.install(archive("index.html"), "second.zip")
        assertNotEquals(a.origin, b.origin)
        assertEquals(a, CourseDeck.parse(a.address, a.title))
        assertEquals("dist/index.html", packages.resource(a, "3")?.readText())
        assertEquals("dist/assets/app.mjs", packages.resource(a, "assets/app.mjs")?.readText())
        assertNull(packages.resource(a, "assets/missing.js"))
        assertNull(packages.resource(a, "../" + b.root + "/index.html"))
        packages.delete(a)
        assertNull(packages.resource(a, ""))
        assertEquals("index.html", packages.resource(b, "")?.readText())
    }

    @Test fun unsafeAndIncompleteImportsLeaveNothing() {
        val packages = CoursePackages(folder.root)
        for (path in listOf("../escape", "dist\\..\\escape", "/root", "dist/a.js", "C:/bad")) {
            assertThrows(IllegalArgumentException::class.java) { packages.install(archive(path), "bad") }
            assertTrue(folder.root.listFiles().orEmpty().isEmpty())
        }
    }

    @Test fun linksAreRestrictedToHttpsOrExplicitPrivateAddresses() {
        for (link in listOf("file:///etc", "javascript:alert(1)", "http://example.org", "http://127.0.0.1",
            "http://172.32.0.1", "http://192.168.0.1@external.com", "https://example.invalid")) {
            assertThrows(IllegalArgumentException::class.java) { CourseDeck.parse(link) }
        }
        assertEquals("https://example.org/2?clicks=1", CourseDeck.parse("https://example.org/2?clicks=1").url)
        val lan = CourseDeck.parse("http://192.168.1.26:3030/3?clicks=2")
        assertEquals("https://192-168-1-26-3030.lan.mathboard.invalid/3?clicks=2", lan.url)
    }
}
