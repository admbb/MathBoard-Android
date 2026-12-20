package com.mathboard.nativeapp.ui.gemini

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetScrollOwnerTest {
    @Test fun onlyStaticFormsUseOuterScroll() {
        val forms = setOf(WorkspaceSheet.LAN_SYNC, WorkspaceSheet.TEXT_INSERT,
            WorkspaceSheet.RENAME_DOC, WorkspaceSheet.VIDEO_INSERT)
        assertEquals(forms, WorkspaceSheet.entries.filter { it.scrollOwner == ScrollOwner.SHELL }.toSet())
    }
}
