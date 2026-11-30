package org.polyfrost.gradle.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.polyfrost.gradle.RuleCatalog
import org.polyfrost.gradle.features.TestFeature

class TestRulesTest {
    @Test
    fun `every test rule is in the catalog under the test feature`() {
        val ids = TestFeature.rules.map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(TestFeature.rules, RuleCatalog.byFeature["test"])
        ids.forEach { assertTrue(RuleCatalog.find(it) != null, it) }
    }
}
