package com.lingowand.app

import com.lingowand.app.core.modelmanager.IntegrityVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IntegrityVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun verifiesExpectedSha256AndRejectsMismatch() {
        val file = tempFolder.newFile("sample.bin")
        file.writeText("LingoWand")

        val digest = IntegrityVerifier.computeSha256(file)
        assertEquals(64, digest.length)
        assertTrue(IntegrityVerifier.verify(file, digest))
        assertFalse(IntegrityVerifier.verify(file, "0".repeat(64)))
    }

    @Test
    fun rejectsMissingOrEmptyFile() {
        val emptyFile = tempFolder.newFile("empty.bin")
        assertFalse(IntegrityVerifier.verify(emptyFile, null))
    }
}
