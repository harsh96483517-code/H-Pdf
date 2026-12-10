// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredFontTraitsTest {

    @Test
    fun monoFontNamesSeenInTheCorpusMatch() {
        val names = listOf(
            "Courier", "Courier-Bold", "CourierNewPSMT", "Courier New", "PDFACourierOblique", "ABCDEF+FreeMono",
            "MPDFAA+DejaVuSansMono", "RobotoMono-Regular", "Consolas", "BeraSansMono-Roman", "CMTT9", "LMMono10-Regular",
            "NimbusMonL-Regu", "LucidaConsole", "LetterGothicStd-BoldSlanted", "SourceCodePro-Regular", "Menlo-Regular",
            "LucidaSansTypewriter", "pcrr8r",
        )
        for (name in names) assertTrue(name, StructuredFontTraits.isMonoName(name))
    }

    @Test
    fun proportionalFontNamesThatLookCloseDoNotMatch() {
        val names = listOf(
            "Monotype Corsiva,Italic", "MonotypeCorsiva", "AmericanTypewriter", "AmericanTypewriter-Bold", "Code2000",
            "Code39-Slim-Regular", "InfoPlus CODE128 12", "HiddenHorzOCR", "MS-Gothic", "ArialMT", "TimesNewRomanPSMT",
            "Museo-300", "GaramondPremrPro",
        )
        for (name in names) assertFalse(name, StructuredFontTraits.isMonoName(name))
    }

    @Test
    fun boldNameHintsMatchTheStylePart() {
        val bold = listOf(
            "Helvetica-Bold", "Arial,Bold", "ABCDEF+Arial-BoldMT", "MyriadPro-Semibold", "Montserrat-SemiBold",
            "Arial-Black", "FranklinGothic-Heavy", "FuturaT-Demi", "LucidaBright-Demi", "ArialRoundedMTBold",
        )
        for (name in bold) assertTrue(name, StructuredFontTraits.isBoldName(name))
        val regular = listOf("BlackChanceryUSRegular", "AcademicSans", "Helvetica", "ArialMT", "Heavyweight")
        for (name in regular) assertFalse(name, StructuredFontTraits.isBoldName(name))
    }

    @Test
    fun italicNameHintsMatchTheStylePart() {
        val italic = listOf(
            "Arial-ItalicMT", "TimesNewRoman,Italic", "Helvetica-Oblique", "MyriadPro-It", "MyriadPro-SemiboldIt",
            "NimbusRomNo9L-ReguItal", "BeraSerif-Roman-Slant_167", "TimesNewRomanPS-BoldItalicMT",
        )
        for (name in italic) assertTrue(name, StructuredFontTraits.isItalicName(name))
        val upright = listOf("DigitalSans", "Italiana", "Helvetica-Light", "ITCFranklinGothicStd-DmCd", "Arial-BoldMT")
        for (name in upright) assertFalse(name, StructuredFontTraits.isItalicName(name))
    }

    @Test
    fun descriptorFlagsAndWeightDecideWithoutAName() {
        val metrics = StructuredPageMetricsBuilder()
            .char('a'.code, fontFlags = StructuredFontTraits.ITALIC_FLAG)
            .char('b'.code, fontFlags = StructuredFontTraits.FORCE_BOLD_FLAG)
            .char('c'.code, fontWeight = 700)
            .char('d'.code, fontFlags = StructuredFontTraits.FIXED_PITCH_FLAG)
            .char('e'.code, fontFlags = -1, fontWeight = -1)
            .build()
        val traits = StructuredFontTraits.forPage(metrics.fontNames)
        assertTrue(traits.isItalic(metrics, 0))
        assertFalse(traits.isBold(metrics, 0))
        assertTrue(traits.isBold(metrics, 1))
        assertTrue(traits.isBold(metrics, 2))
        assertTrue(traits.isMono(metrics, 3))
        assertFalse(traits.isMono(metrics, 4) || traits.isBold(metrics, 4) || traits.isItalic(metrics, 4))
    }

    @Test
    fun namesDecideThroughTheCharacterNameIndex() {
        val metrics = StructuredPageMetricsBuilder()
            .char('a'.code, fontName = "Courier")
            .char('b'.code, fontName = "Times-BoldItalic")
            .char('c'.code)
            .build()
        val traits = StructuredFontTraits.forPage(metrics.fontNames)
        assertTrue(traits.isMono(metrics, 0))
        assertTrue(traits.isBold(metrics, 1) && traits.isItalic(metrics, 1))
        assertFalse(traits.isMono(metrics, 2) || traits.isBold(metrics, 2) || traits.isItalic(metrics, 2))
    }
}
