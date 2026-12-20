package com.mathboard.nativeapp.ui.gemini

internal val WorkspaceSheet.scrollOwner: ScrollOwner
    get() = when (this) {
        WorkspaceSheet.VIDEO_INSERT, WorkspaceSheet.RENAME_DOC,
        WorkspaceSheet.LAN_SYNC, WorkspaceSheet.TEXT_INSERT -> ScrollOwner.SHELL
        WorkspaceSheet.INSERT_HUB, WorkspaceSheet.BRUSH_PAPER, WorkspaceSheet.NOTEBOOK,
        WorkspaceSheet.FORMULA_EDITOR, WorkspaceSheet.RUST_CALC, WorkspaceSheet.CALCULATOR,
        WorkspaceSheet.BOOKSHELF, WorkspaceSheet.PAGE_NAV, WorkspaceSheet.MORE_HUB,
        WorkspaceSheet.SETTINGS, WorkspaceSheet.OCR_RESULT -> ScrollOwner.CONTENT
    }
