package com.lingowand.app

import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.ScriptFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageRegistryTest {

    @Test
    fun priorityLanguagesIncludeEnglishHindiBengaliOdia() {
        val codes = LanguageRegistry.priorityLanguages.map { it.code }
        assertEquals(listOf("en", "hi", "bn", "or"), codes)
    }

    @Test
    fun capabilityFlagsDoNotClaimUnsupportedEngines() {
        val odia = LanguageRegistry.findByCode("or")
        assertNotNull(odia)
        assertEquals(ScriptFamily.ODIA, odia!!.scriptFamily)
        assertEquals("ori", odia.tesseractCode)
        assertFalse(odia.mlKitTranslationSupported)
        assertFalse(odia.mlKitOcrSupported)

        val bengali = LanguageRegistry.findByCode("bn")
        assertNotNull(bengali)
        assertTrue(bengali!!.mlKitTranslationSupported)
        assertFalse(bengali.mlKitOcrSupported)
        assertFalse(bengali.paddleOcrSupported)
        assertEquals("ben", bengali.tesseractCode)
    }
}
