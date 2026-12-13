package io.github.comenia.som.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun compareVersions() {
        assertTrue(UpdateChecker.isNewer("0.10.0", "0.9.0"))
        assertTrue(UpdateChecker.isNewer("1.0.0", "0.99.9"))
        assertTrue(UpdateChecker.isNewer("0.9.1", "0.9.0"))
        assertFalse(UpdateChecker.isNewer("0.9.0", "0.9.0"))
        assertFalse(UpdateChecker.isNewer("0.8.5", "0.9.0"))
    }
}
