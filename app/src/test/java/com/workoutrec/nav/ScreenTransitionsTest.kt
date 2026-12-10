package com.workoutrec.nav

import com.workoutrec.Routes
import com.workoutrec.log.LogRoutes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTransitionsTest {

    @Test
    fun `switching tabs and leaving setup is instant`() {
        assertFalse(ScreenTransitions.fades(Routes.HOME, LogRoutes.WORKOUTS))
        assertFalse(ScreenTransitions.fades(LogRoutes.DAY, TabRoutes.MONEY))
        assertFalse(ScreenTransitions.fades(Routes.SETUP, Routes.HOME))
        assertFalse(ScreenTransitions.fades(null, null))
    }

    @Test
    fun `screens of one tab fade`() {
        assertTrue(ScreenTransitions.fades(Routes.HOME, LogRoutes.PICKER))
        assertTrue(ScreenTransitions.fades(TabRoutes.EXERCISE, TabRoutes.EXERCISES))
    }
}
