// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentEditBlockTest {
    @Test fun anOrdinarySessionThatIsNotSavingMayEdit() {
        assertNull(documentEditBlock(isIncognito = false, isSaving = false))
    }

    @Test fun incognitoBlocksEditing() {
        assertEquals(DocumentEditBlock.INCOGNITO, documentEditBlock(isIncognito = true, isSaving = false))
    }

    @Test fun incognitoIsReportedEvenWhileASaveRuns() {
        assertEquals(DocumentEditBlock.INCOGNITO, documentEditBlock(isIncognito = true, isSaving = true))
    }

    @Test fun aRunningSaveBlocksEditingInAnOrdinarySession() {
        assertEquals(DocumentEditBlock.SAVING, documentEditBlock(isIncognito = false, isSaving = true))
    }
}
