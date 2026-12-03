package com.cue.pocketappbuilder

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.cue.pocketappbuilder.core.model.ProjectTemplate
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.runners.MethodSorters
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PocketAppStudioUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** Opens the side drawer from any top-level screen and taps one entry. */
    private fun drawer(tag: String) {
        composeRule.waitForIdle()
        if (composeRule.onAllNodesWithTag("open_drawer").fetchSemanticsNodes().isEmpty()) back()
        composeRule.onNodeWithTag("open_drawer").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `drawer destinations switch cleanly and settings theme and diagnostic dialog work`() {
        composeRule.waitForIdle()

        // My apps is the home screen
        composeRule.onNodeWithTag("new_project_fab").assertIsDisplayed()

        // Every drawer destination opens
        drawer("drawer_playground")
        composeRule.onNodeWithTag("start_screen").assertIsDisplayed()
        drawer("drawer_history")
        drawer("drawer_gallery")
        drawer("drawer_dashboard")
        drawer("nav_tab_projects")
        composeRule.onNodeWithTag("new_project_fab").assertIsDisplayed()

        // Settings: toggle Dark theme, switch to MIUIX, open the Diagnostic Report
        drawer("nav_tab_settings")
        openSettingsSection("color")
        composeRule.onNodeWithTag("theme_chip_dark").performScrollTo().performClick()
        composeRule.waitForIdle()

        clickInSection("color", "ui_style_chip_miuix")
        composeRule.waitForIdle()

        clickInSection("cache", "settings_view_diagnostic_button")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Diagnostic Report").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Diagnostic Report").assertIsDisplayed()
        composeRule.onNodeWithText("Not now").performClick()
        composeRule.waitForIdle()

        // Back to Material 3 + Light mode, and verify Starter/Advanced mode toggle
        openSettingsSection("color")
        composeRule.onNodeWithTag("ui_style_chip_material_you").performScrollTo().performClick()
        composeRule.waitForIdle()
        clickInSection("color", "theme_chip_light")
        composeRule.waitForIdle()
        clickInSection("color", "studio_mode_chip_starter")
        composeRule.waitForIdle()
        clickInSection("color", "studio_mode_chip_advanced")
        composeRule.waitForIdle()
    }

    @Test
    fun `create edit save across templates and preserve project across activity recreation`() {
        composeRule.waitForIdle()

        // Create a project for each template type (Build by hand), each opens in the Code tab
        for ((idx, tpl) in ProjectTemplate.entries.withIndex()) {
            if (composeRule.onAllNodesWithTag("new_project_fab").fetchSemanticsNodes().isEmpty()) back()
            composeRule.onNodeWithTag("new_project_fab").performClick()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("new_project_name_input").fetchSemanticsNodes().isNotEmpty()
            }

            val name = "Demo_$idx"
            composeRule.onNodeWithTag("new_project_name_input").performTextReplacement(name)
            composeRule.onNodeWithTag("new_project_package_input").performTextReplacement("com.cue.demo$idx")
            composeRule.onNodeWithTag("template_option_${tpl.id}").performClick()
            composeRule.onNodeWithTag("confirm_create_project_button").performClick()

            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithText("Saved •", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithText("Unsaved", substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            if (idx != ProjectTemplate.entries.lastIndex) back()
        }

        // Edit and save active file
        composeRule.onNodeWithTag("code_editor_input").performTextInput("\n// edited-in-ui-test")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_file_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Saved •", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        // Recreate Activity (simulates rotation / configuration change): the project view comes back
        composeRule.activityRule.scenario.recreate()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("project_view").fetchSemanticsNodes().isNotEmpty()
        }
        back()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("projects_list").fetchSemanticsNodes().isNotEmpty()
        }
        // The list is lazy: scroll each expected item into composition before asserting it.
        composeRule.onNodeWithTag("projects_list").performScrollToNode(hasText("${ProjectTemplate.entries.size} total", substring = true))
        assertTrue(composeRule.onAllNodesWithText("${ProjectTemplate.entries.size} total", substring = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag("projects_list").performScrollToNode(hasText("Demo_4", substring = true))
        assertTrue(composeRule.onAllNodesWithText("Demo_4", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    /** Style/theme switches rebuild the tree; retry and reopen the section if the node vanished. */
    private fun clickInSection(rowKey: String, tag: String) {
        repeat(3) { attempt ->
            composeRule.waitForIdle()
            if (attempt > 0 || composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) runCatching { openSettingsSection(rowKey) }
            val ok = runCatching { composeRule.onNodeWithTag(tag).performScrollTo().performClick() }.isSuccess
            if (ok) { composeRule.waitForIdle(); return }
            if (attempt == 2) composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        }
    }

    /** Settings is a searchable list now; open one detail page by its row key. */
    private fun openSettingsSection(rowKey: String) {
        if (composeRule.onAllNodesWithTag("settings_back").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("settings_back").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("settings_row_$rowKey").performScrollTo().performClick()
        composeRule.waitForIdle()
    }
}
