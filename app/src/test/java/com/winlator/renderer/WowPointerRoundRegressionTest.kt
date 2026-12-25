package com.winlator.renderer

import org.junit.Assert.assertEquals
import org.junit.Test

class WowPointerRoundRegressionTest {
    @Test fun fitTouchUsesTheSameFractionalOriginAsTheVulkanPicture() {
        val geometry = ViewTransformation().apply { update(2688, 1216, 1280, 720) }
        val rendered = (2688f - 1280 * geometry.aspect) * 0.5f + 320 * geometry.aspect
        val inverse = InputTransform.inverse(InputTransform.FIT, 2688, 1216, 1280, 720)
        assertEquals(320f, (rendered - inverse[0]) * inverse[2], 0.001f)
    }
}
