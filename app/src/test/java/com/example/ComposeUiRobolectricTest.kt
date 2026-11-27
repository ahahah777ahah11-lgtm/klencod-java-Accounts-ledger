package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComposeUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `home screen and bottom navigation tabs work across screens`() {
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.ui.MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_dashboard").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_customers").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_operations").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_more").assertIsDisplayed()

        // Navigate to Dashboard
        composeRule.onNodeWithTag("nav_dashboard").performClick()
        composeRule.waitForIdle()

        // Navigate to Customers and verify FAB is displayed
        composeRule.onNodeWithTag("nav_customers").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fab_add_customer").assertIsDisplayed()

        // Navigate to Operations Hub
        composeRule.onNodeWithTag("nav_operations").performClick()
        composeRule.waitForIdle()

        // Navigate to More Hub
        composeRule.onNodeWithTag("nav_more").performClick()
        composeRule.waitForIdle()
    }
}
