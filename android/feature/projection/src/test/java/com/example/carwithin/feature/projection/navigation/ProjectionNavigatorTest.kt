package com.example.carwithin.feature.projection.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectionNavigatorTest {
    @Test fun backReturnsToTheRightParent() {
        val navigator = ProjectionNavigator()
        navigator.open(Screen.Settings)
        navigator.showOutput(Screen.Settings)
        assertEquals(Screen.Output, navigator.current)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)
        navigator.open(Screen.About)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)
        navigator.back()
        assertEquals(Screen.Home, navigator.current)

        navigator.showOutput(Screen.Home)
        navigator.back()
        assertEquals(Screen.Home, navigator.current)
    }

    @Test fun depthMatchesNestedOutputRule() {
        val navigator = ProjectionNavigator()
        navigator.open(Screen.Settings)
        navigator.showOutput(Screen.Settings)
        assertEquals(2, navigator.depth(Screen.Output))
        assertEquals(1, navigator.depth(Screen.Settings))
        assertEquals(2, navigator.depth(Screen.Sound))
        navigator.back()
        navigator.showOutput(Screen.Home)
        assertEquals(1, navigator.depth(Screen.Output))
        assertEquals(0, navigator.depth(Screen.Home))
    }
}
