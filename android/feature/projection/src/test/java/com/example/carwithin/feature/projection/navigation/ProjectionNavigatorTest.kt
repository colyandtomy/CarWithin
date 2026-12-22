package com.example.carwithin.feature.projection.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionNavigatorTest {
    @Test fun tabsAndSubPagesReturnToTheirParents() {
        val navigator = ProjectionNavigator()
        assertEquals(Screen.Home, navigator.current)
        assertTrue(Screen.Home.isTab())

        navigator.openTab(Screen.Console)
        assertEquals(Screen.Console, navigator.current)
        assertEquals(0, navigator.state.value.direction)

        navigator.openConnection(Screen.Console)
        assertEquals(Screen.Connection, navigator.current)
        navigator.back()
        assertEquals(Screen.Console, navigator.current)

        navigator.back()
        assertEquals(Screen.Home, navigator.current)

        navigator.openTab(Screen.Settings)
        navigator.openVehicleName()
        assertEquals(Screen.VehicleName, navigator.current)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)

        navigator.open(Screen.Sound)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)
        navigator.back()
        assertEquals(Screen.Home, navigator.current)
    }

    @Test fun onboardingFlowAndManagementBackDestination() {
        val navigator = ProjectionNavigator()
        navigator.openOnboarding(Screen.Home)
        assertEquals(Screen.Welcome, navigator.current)
        assertTrue(Screen.Welcome.isOnboarding())

        navigator.openPermissions(management = false)
        assertEquals(Screen.Permissions, navigator.current)
        navigator.back()
        assertEquals(Screen.Welcome, navigator.current)

        navigator.openComponents(management = false)
        assertEquals(Screen.Components, navigator.current)
        navigator.back()
        assertEquals(Screen.Permissions, navigator.current)

        navigator.finishOnboarding(Screen.Home)
        assertEquals(Screen.Home, navigator.current)

        navigator.openPermissions(management = true, parent = Screen.Settings)
        assertTrue(navigator.state.value.onboardingManagement)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)
        assertTrue(navigator.state.value.current.isTab())

        navigator.openComponents(management = true, parent = Screen.Settings)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)
    }

    @Test fun scanKeepsConnectionAsParentAndFullscreenReturnsToOriginTab() {
        val navigator = ProjectionNavigator()
        navigator.openTab(Screen.Settings)
        navigator.openConnection(Screen.Settings)
        navigator.openScan(Screen.Connection)
        assertEquals(Screen.Scan, navigator.current)
        navigator.back()
        assertEquals(Screen.Connection, navigator.current)
        navigator.back()
        assertEquals(Screen.Settings, navigator.current)

        navigator.openTab(Screen.Console)
        navigator.openFullscreen()
        assertEquals(Screen.Fullscreen, navigator.current)
        assertFalse(navigator.current.isTab())
        navigator.back()
        assertEquals(Screen.Console, navigator.current)
    }
}

private fun ProjectionNavigator.openVehicleName() = open(Screen.VehicleName)
