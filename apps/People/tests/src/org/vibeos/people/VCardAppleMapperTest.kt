/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.people

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM tests for Apple vCard label mapping, date normalization, block splitting, and formatting. */
class VCardAppleMapperTest {

    @Test
    fun unwrapAppleLabelsAndMapStandardAndCustomTypes() {
        assertEquals("Mobile", VCardAppleMapper.unwrapAppleLabel("_\$!<Mobile>!\$_"))
        assertEquals("HomePage", VCardAppleMapper.unwrapAppleLabel("_\$!<HomePage>!\$_"))
        assertEquals("Direct Line", VCardAppleMapper.unwrapAppleLabel("  Direct Line  "))

        assertEquals(VCardTypedLabel(VCardPhoneKind.MOBILE), VCardAppleMapper.mapApplePhoneLabel("_\$!<Mobile>!\$_"))
        assertEquals(VCardTypedLabel(VCardPhoneKind.MAIN), VCardAppleMapper.mapApplePhoneLabel("_\$!<Main>!\$_"))
        assertEquals(VCardTypedLabel(VCardPhoneKind.FAX_WORK), VCardAppleMapper.mapApplePhoneLabel("_\$!<WorkFAX>!\$_"))
        assertEquals(VCardTypedLabel(VCardPhoneKind.CUSTOM, "Direct Line"), VCardAppleMapper.mapApplePhoneLabel("Direct Line"))
        assertEquals(VCardTypedLabel(VCardPhoneKind.CUSTOM, "iPhone"), VCardAppleMapper.mapApplePhoneLabel("iPhone"))

        assertEquals(VCardTypedLabel(VCardEmailKind.HOME), VCardAppleMapper.mapAppleEmailLabel("_\$!<Home>!\$_"))
        assertEquals(VCardTypedLabel(VCardEmailKind.CUSTOM, "Studio"), VCardAppleMapper.mapAppleEmailLabel("Studio"))

        assertEquals(VCardTypedLabel(VCardPostalKind.WORK), VCardAppleMapper.mapApplePostalLabel("_\$!<Work>!\$_"))
        assertEquals(VCardTypedLabel(VCardPostalKind.CUSTOM, "Workshop"), VCardAppleMapper.mapApplePostalLabel("Workshop"))

        assertEquals(VCardTypedLabel(VCardWebsiteKind.HOMEPAGE), VCardAppleMapper.mapAppleUrlLabel("_\$!<HomePage>!\$_"))
        assertEquals(VCardTypedLabel(VCardWebsiteKind.CUSTOM, "Portfolio"), VCardAppleMapper.mapAppleUrlLabel("Portfolio"))

        assertEquals(VCardTypedLabel(VCardEventKind.ANNIVERSARY), VCardAppleMapper.mapAppleEventLabel("_\$!<Anniversary>!\$_"))
        assertEquals(VCardTypedLabel(VCardEventKind.ANNIVERSARY), VCardAppleMapper.mapAppleEventLabel(null))
        assertEquals(VCardTypedLabel(VCardEventKind.OTHER), VCardAppleMapper.mapAppleEventLabel("_\$!<Other>!\$_"))
        assertEquals(VCardTypedLabel(VCardEventKind.CUSTOM, "Graduation"), VCardAppleMapper.mapAppleEventLabel("Graduation"))

        assertEquals(VCardTypedLabel(VCardRelationKind.SPOUSE), VCardAppleMapper.mapAppleRelationLabel("_\$!<Spouse>!\$_"))
        assertEquals(VCardTypedLabel(VCardRelationKind.DOMESTIC_PARTNER), VCardAppleMapper.mapAppleRelationLabel("_\$!<DomesticPartner>!\$_"))
        assertEquals(VCardTypedLabel(VCardRelationKind.CUSTOM, "Mentor"), VCardAppleMapper.mapAppleRelationLabel("Mentor"))
    }

    @Test
    fun normalizeDatesIncludingNoYearAndAppleOmitYear() {
        assertEquals("1990-05-14", VCardAppleMapper.normalizeVCardDate("1990-05-14"))
        assertEquals("1990-05-14", VCardAppleMapper.normalizeVCardDate("19900514"))
        assertEquals("1990-05-14", VCardAppleMapper.normalizeVCardDate("1990-05-14T00:00:00Z"))
        assertEquals("--05-14", VCardAppleMapper.normalizeVCardDate("1604-05-14", omitYear = "1604"))
        assertEquals("--05-14", VCardAppleMapper.normalizeVCardDate("16040514", omitYear = "1604"))
        assertEquals("1985-05-14", VCardAppleMapper.normalizeVCardDate("1985-05-14", omitYear = "1604"))
        assertEquals("--07-04", VCardAppleMapper.normalizeVCardDate("--0704"))
        assertEquals("--07-04", VCardAppleMapper.normalizeVCardDate("--07-04"))
    }

    @Test
    fun parseSocialProfilesIntoWebsitesAndImHandles() {
        assertEquals(
            SocialProfileTarget.Website("https://twitter.com/sampleuser", "Twitter"),
            VCardAppleMapper.parseSocialProfile("twitter", "sampleuser", "https://twitter.com/sampleuser"),
        )
        assertEquals(
            SocialProfileTarget.Website("https://example.test/profile", null),
            VCardAppleMapper.parseSocialProfile(null, null, "https://example.test/profile"),
        )
        assertEquals(
            SocialProfileTarget.Im("sampleuser", "Instagram"),
            VCardAppleMapper.parseSocialProfile("instagram", "sampleuser", "x-apple:sampleuser"),
        )
        assertEquals(
            SocialProfileTarget.Im("samplehandle", "LinkedIn"),
            VCardAppleMapper.parseSocialProfile("linkedin", null, "x-apple:samplehandle"),
        )
        assertNull(VCardAppleMapper.parseSocialProfile("twitter", null, "   "))
    }

    @Test
    fun mimeTypeFilenameAndCopyHelpers() {
        assertTrue(VCardAppleMapper.isLikelyVCardFile("text/x-vcard", "file"))
        assertTrue(VCardAppleMapper.isLikelyVCardFile("text/vcard; charset=utf-8", null))
        assertTrue(VCardAppleMapper.isLikelyVCardFile("text/directory", null))
        assertTrue(VCardAppleMapper.isLikelyVCardFile("application/octet-stream", "iPhone_Contacts.VCF"))
        assertFalse(VCardAppleMapper.isLikelyVCardFile("application/pdf", "notes.pdf"))

        assertEquals("Anna_Weber.vcf", VCardAppleMapper.sanitizeVCardFileName("Anna Weber"))
        assertEquals("contact.vcf", VCardAppleMapper.sanitizeVCardFileName("   ///  "))

        assertEquals(
            "Import 1 person from Anna.vcf?",
            VCardAppleMapper.formatImportConfirmMessage(1, "Anna.vcf"),
        )
        assertEquals(
            "Import 42 people from contacts.vcf?",
            VCardAppleMapper.formatImportConfirmMessage(42, "contacts.vcf"),
        )
        assertEquals("Imported 1 contact", VCardAppleMapper.formatImportedNotification(1))
        assertEquals("Imported 25 contacts", VCardAppleMapper.formatImportedNotification(25))
        assertEquals("Exported 1 contact", VCardAppleMapper.formatExportedNotification(1))
        assertEquals("Exported 84 contacts", VCardAppleMapper.formatExportedNotification(84))
    }

    @Test
    fun streamingBlockSplitterHandlesBomMixedVersionsAndCancellation() {
        val raw = "\uFEFF" +
            "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:First Person\r\nEND:VCARD\r\n" +
            "\n" +
            "BEGIN:VCARD\nVERSION:2.1\nFN:Second Person\nEND:VCARD\n" +
            "BEGIN:VCARD\r\nVERSION:4.0\r\nFN:Third Person\r\nEND:VCARD\r\n"
        val bytes = raw.toByteArray(StandardCharsets.UTF_8)

        val summary = VCardAppleMapper.inspectStream(ByteArrayInputStream(bytes))
        assertEquals(3, summary.entryCount)
        assertEquals(VCardVersionHint.V30, summary.firstVersion)

        val blocks = mutableListOf<RawVCardBlock>()
        VCardAppleMapper.forEachVCardBlock(ByteArrayInputStream(bytes)) { blocks.add(it) }
        assertEquals(3, blocks.size)
        assertEquals(VCardVersionHint.V30, blocks[0].versionHint)
        assertEquals(VCardVersionHint.V21, blocks[1].versionHint)
        assertEquals(VCardVersionHint.V40, blocks[2].versionHint)

        // Cancellation stops immediately after the first block.
        val stopped = mutableListOf<RawVCardBlock>()
        VCardAppleMapper.forEachVCardBlock(
            input = ByteArrayInputStream(bytes),
            shouldContinue = { stopped.size < 1 },
        ) { stopped.add(it) }
        assertEquals(1, stopped.size)
    }
}
