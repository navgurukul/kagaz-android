package org.kagaz.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrDefaultsTest {
    private val beforePhoneLanguageDefault = Ocr.PHONE_LANGUAGE_DEFAULT_SINCE - 1
    private val after = Ocr.PHONE_LANGUAGE_DEFAULT_SINCE + 1

    @Test fun upgradeFromBeforeTheChangeKeepsLatinOnAHindiPhone() {
        assertEquals(Ocr.LATIN, Ocr.startScript(null, beforePhoneLanguageDefault, "hi"))
        assertEquals(Ocr.LATIN, Ocr.startScript(null, beforePhoneLanguageDefault, "ja"))
    }

    @Test fun newInstallFollowsThePhoneLanguage() {
        assertEquals(Ocr.DEVANAGARI, Ocr.startScript(null, after, "hi"))
        assertEquals(Ocr.LATIN, Ocr.startScript(null, after, "en"))
    }

    @Test fun aChoiceMadeInSettingsAlwaysWins() {
        assertEquals(Ocr.KOREAN, Ocr.startScript(Ocr.KOREAN, beforePhoneLanguageDefault, "en"))
        assertEquals(Ocr.LATIN, Ocr.startScript(Ocr.LATIN, after, "hi"))
    }

    @Test fun unknownInstallTimeCountsAsNew() {
        // firstInstallMillis falls back to Long.MAX_VALUE when the package info can't be read.
        assertEquals(Ocr.DEVANAGARI, Ocr.startScript(null, Long.MAX_VALUE, "hi"))
    }

    @Test fun prefetchOnlyOnUnmeteredNetworksAndNeverForLatin() {
        assertTrue(Ocr.shouldPrefetch(Ocr.DEVANAGARI, metered = false))
        assertFalse(Ocr.shouldPrefetch(Ocr.DEVANAGARI, metered = true))
        assertFalse(Ocr.shouldPrefetch(Ocr.LATIN, metered = false))
    }
}
