package com.artificialfear.tars.car

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run on its own by test.sh, after the mic and "appear on top" are allowed. The emulator hears silence, so this
 *  checks that the listening screen opens and gives a reason back, not that speech is understood. */
@RunWith(AndroidJUnit4::class)
class TalkTest {
    @Test fun theListeningScreenOpensAndAnswers() {
        val context: Context = ApplicationProvider.getApplicationContext()
        assertTrue("appear on top is allowed", Settings.canDrawOverlays(context))
        var way = ""; var why = ""
        try { way = Listen.hear(context).way } catch (e: Listen.Failed) { way = e.way; why = e.message.orEmpty() }
        println("TALK way=$way why=$why")
        assertEquals("listening screen", way)
        assertTrue("it opened: $why", Listen.screenOpened)
    }
}
