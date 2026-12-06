package com.flowchat.app.data.security

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class BackupRulesContractTest {
    private val privateData = listOf(
        "database" to "flowchat.db",
        "database" to "flowchat.db-wal",
        "file" to "attachments/images/photo.png",
        "file" to "terminal/workspaces/chat/phone/result.txt",
        "file" to "workspace-transfers/chat.json",
        "file" to "memory_store.json",
        "sharedpref" to "api_keys.xml"
    )

    @Test fun manifestUsesBothPlatformRuleFormats() {
        val app = xml("AndroidManifest.xml").section("application")
        assertEquals("true", app.getAttribute("android:allowBackup"))
        assertEquals("@xml/backup_rules", app.getAttribute("android:fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttribute("android:dataExtractionRules"))
    }

    @Test fun cloudBackupsOnlyIncludeAppearanceAndLanguageOnEverySupportedAndroidVersion() {
        for (rules in listOf(xml("res/xml/backup_rules.xml"), xml("res/xml-v28/backup_rules.xml"),
            xml("res/xml/data_extraction_rules.xml").section("cloud-backup"))) {
            privateData.forEach { (domain, path) -> assertFalse(path, eligible(rules, domain, path, false)) }
            assertFalse(eligible(rules, "sharedpref", "app_controls.xml", false))
            assertTrue(eligible(rules, "sharedpref", "app_appearance.xml", false))
            assertTrue(eligible(rules, "sharedpref", "flowchat_settings.xml", false))
        }
    }

    @Test fun directTransferStillIncludesUserFilesOnSupportedVersionsAndExcludesSecrets() {
        val oreo = xml("res/xml/backup_rules.xml")
        val pie = xml("res/xml-v28/backup_rules.xml")
        val modern = xml("res/xml/data_extraction_rules.xml").section("device-transfer")
        privateData.forEach { (domain, path) ->
            assertFalse(path, eligible(oreo, domain, path, true))
            val allowed = path !in setOf("api_keys.xml", "memory_store.json")
            assertEquals(path, allowed, eligible(pie, domain, path, true))
            assertEquals(path, allowed, eligible(modern, domain, path, true))
        }
    }

    private fun xml(path: String): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main", path)).documentElement

    private fun Element.section(tag: String) = getElementsByTagName(tag).item(0) as Element

    private fun eligible(rules: Element, domain: String, path: String, deviceTransfer: Boolean): Boolean {
        fun matches(entry: Element) = entry.getAttribute("domain") == domain && entry.getAttribute("path").let {
            it == "." || it == path || path.startsWith("$it/")
        }
        fun entries(tag: String) = rules.getElementsByTagName(tag).let { nodes ->
            (0 until nodes.length).map { nodes.item(it) as Element }
        }
        if (entries("exclude").any(::matches)) return false
        val includes = entries("include")
        return includes.isEmpty() || includes.any {
            matches(it) && (it.getAttribute("requireFlags").isEmpty() ||
                deviceTransfer && it.getAttribute("requireFlags") == "deviceToDeviceTransfer")
        }
    }
}
