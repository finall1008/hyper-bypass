package dev.finall.hyperbypass

import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.receiver.AutomationContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutomationReceiverTest {

    @Test
    fun parsesModeNamesCaseInsensitively() {
        assertEquals(OverrideMode.AUTO, AutomationContract.parseMode("auto"))
        assertEquals(OverrideMode.AUTO, AutomationContract.parseMode("AUTO"))
        assertEquals(OverrideMode.AUTO, AutomationContract.parseMode(" Auto "))
        assertEquals(OverrideMode.FORCE_ON, AutomationContract.parseMode("force"))
        assertEquals(OverrideMode.FORCE_ON, AutomationContract.parseMode("force_on"))
        assertEquals(OverrideMode.FORCE_ON, AutomationContract.parseMode("FORCE_ON"))
        assertEquals(OverrideMode.PAUSED, AutomationContract.parseMode("paused"))
        assertEquals(OverrideMode.PAUSED, AutomationContract.parseMode("PAUSED"))
        assertNull(AutomationContract.parseMode(null))
        assertNull(AutomationContract.parseMode(""))
        assertNull(AutomationContract.parseMode("bogus"))
    }

    @Test
    fun parsesEnabledValuesCaseInsensitively() {
        assertEquals(true, AutomationContract.parseEnabled("true"))
        assertEquals(true, AutomationContract.parseEnabled("TRUE"))
        assertEquals(true, AutomationContract.parseEnabled("on"))
        assertEquals(true, AutomationContract.parseEnabled("ON"))
        assertEquals(true, AutomationContract.parseEnabled("1"))
        assertEquals(false, AutomationContract.parseEnabled("false"))
        assertEquals(false, AutomationContract.parseEnabled("off"))
        assertEquals(false, AutomationContract.parseEnabled("0"))
        assertEquals(false, AutomationContract.parseEnabled(" False "))
        assertNull(AutomationContract.parseEnabled(null))
        assertNull(AutomationContract.parseEnabled(""))
        assertNull(AutomationContract.parseEnabled("maybe"))
    }
}
