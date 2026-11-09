package com.daybook.app.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoSnackTest {
    @Test fun existingTokenOnFirstCompositionIsNotReplayed() = assertFalse(undoSnackShouldShow(3, 3))
    @Test fun zeroTokenNeverShows() = assertFalse(undoSnackShouldShow(0, 0))
    @Test fun bumpedTokenShows() = assertTrue(undoSnackShouldShow(4, 3))
}
