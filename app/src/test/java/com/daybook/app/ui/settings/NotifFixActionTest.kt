package com.daybook.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class NotifFixActionTest {
    @Test fun preTiramisuOpensSettings() =
        assertEquals(NotifFixAction.OPEN_SETTINGS, notifFixAction(32, false, false, false))

    @Test fun grantedOpensSettings() =
        assertEquals(NotifFixAction.OPEN_SETTINGS, notifFixAction(34, true, true, false))

    @Test fun neverAskedRequests() =
        assertEquals(NotifFixAction.REQUEST, notifFixAction(34, false, false, false))

    @Test fun deniedOnceWithRationaleRequests() =
        assertEquals(NotifFixAction.REQUEST, notifFixAction(34, false, true, true))

    @Test fun permanentlyDeniedOpensSettings() =
        assertEquals(NotifFixAction.OPEN_SETTINGS, notifFixAction(34, false, true, false))
}
