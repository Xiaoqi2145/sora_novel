package com.cyh128.hikari_novel.data.repository.epub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Validates the archive contract the exporter relies on. The exporter itself
 * needs Android's Context, so this test builds the same skeleton without Room
 * and verifies the EPUB-specific invariants.
 */
class EpubArchiveTest {
    @Test
    fun mimetypeIsFirstAndStored() {
        val file = File.createTempFile("epub-archive", ".epub")
        try {
            ZipOutputStream(file.outputStream().buffered()).use { zip ->
                val payload = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
                val entry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = payload.size.toLong()
                    compressedSize = payload.size.toLong()
                    crc = CRC32().apply { update(payload) }.value
                }
                zip.putNextEntry(entry)
                zip.write(payload)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
                        .toByteArray(StandardCharsets.UTF_8)
                )
                zip.closeEntry()
            }

            ZipFile(file).use { archive ->
                val first = archive.entries().nextElement()
                assertEquals("mimetype", first.name)
                assertEquals(ZipEntry.STORED, first.method)
                assertEquals(
                    "application/epub+zip",
                    archive.getInputStream(first).bufferedReader().readText()
                )
                assertTrue(archive.getEntry("META-INF/container.xml") != null)
            }
        } finally {
            file.delete()
        }
    }

}
