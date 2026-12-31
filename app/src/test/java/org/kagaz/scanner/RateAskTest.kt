package org.kagaz.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateAskTest {
    private fun opened(n: Int, s: RateAsk = RateAsk()) = (1..n).fold(s) { a, _ -> a.opened() }

    @Test fun notBeforeEnoughOpensAndScans() {
        assertFalse(opened(2).didSomething().didSomething().shouldAsk)   // only 2 opens
        assertFalse(opened(5).didSomething().shouldAsk)                  // only 1 scan saved
        assertTrue(opened(3).didSomething().didSomething().shouldAsk)
    }

    @Test fun rateStopsAsking() {
        assertFalse(opened(10).didSomething().didSomething().rate().shouldAsk)
    }

    @Test fun notNowWaitsFiveOpensThenStopsAfterTwo() {
        val first = opened(3).didSomething().didSomething().later()
        assertFalse(opened(4, first).shouldAsk)
        val again = opened(5, first)
        assertTrue(again.shouldAsk)
        assertFalse(opened(20, again.later()).shouldAsk)
    }

    @Test fun anOldPlayPromptCountsAsOneNotNow() {
        // People who already saw Play's own rating sheet (before the card) get the card at most once.
        val s = opened(3, RateAsk(done = 3, notNow = 1))
        assertTrue(s.shouldAsk)
        assertFalse(opened(20, s.later()).shouldAsk)
    }
}
