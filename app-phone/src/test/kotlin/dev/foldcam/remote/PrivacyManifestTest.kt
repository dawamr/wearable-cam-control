package dev.foldcam.remote

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private val DOMAINS = setOf("root", "file", "database", "sharedpref", "external")

/** Kunci pasangan tidak boleh ikut ke cloud atau ke HP lain; allowBackup saja tidak menjamin itu di API 31+. */
class PrivacyManifestTest {
    // Test dijalankan dari folder modul app-phone.
    private val apps = listOf(File("src/main"), File("../app-wear/src/main"))

    private fun parse(file: File): Element =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(file)
            .documentElement

    private fun Element.children(tag: String): List<Element> {
        val found = getElementsByTagName(tag)
        return List(found.length) { found.item(it) as Element }
    }

    @Test
    fun bothAppsKeepEverythingOutOfCloudBackupAndDeviceTransfer() {
        apps.forEach { main ->
            val application = parse(File(main, "AndroidManifest.xml")).children("application").single()
            assertEquals("$main", "false", application.getAttribute("android:allowBackup"))
            assertEquals("$main", "@xml/data_extraction_rules", application.getAttribute("android:dataExtractionRules"))

            val rules = parse(File(main, "res/xml/data_extraction_rules.xml"))
            listOf("cloud-backup", "device-transfer").forEach { section ->
                val excluded = rules.children(section).single().children("exclude")
                assertEquals("$main $section", DOMAINS, excluded.map { it.getAttribute("domain") }.toSet())
                assertEquals("$main $section", setOf("."), excluded.map { it.getAttribute("path") }.toSet())
            }
        }
    }
}
