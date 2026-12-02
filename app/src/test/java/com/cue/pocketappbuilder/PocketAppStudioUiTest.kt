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

    @Test
    fun `bottom tabs switch cleanly and settings theme and diagnostic dialog work`() {
        composeRule.waitForIdle()

        // Projects tab is initial
        composeRule.onNodeWithTag("nav_tab_projects").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("new_project_fab").assertIsDisplayed()

        // Navigate across all 5 tabs
        listOf("agent", "files", "build", "settings", "projects").forEach { tab ->
            composeRule.onNodeWithTag("nav_tab_$tab").performClick()
            composeRule.waitForIdle()
        }

        // Go to Settings, toggle Dark theme, switch to MIUIX UI style, navigate tabs, then open Diagnostic Report
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.waitForIdle()
        openSettingsSection("color")
        composeRule.onNodeWithTag("theme_chip_dark").performScrollTo().performClick()
        composeRule.waitForIdle()

        clickInSection("color", "ui_style_chip_miuix")
        composeRule.waitForIdle()

        listOf("projects", "build", "settings").forEach { tab ->
            composeRule.onNodeWithTag("nav_tab_$tab").performClick()
            composeRule.waitForIdle()
        }

        clickInSection("cache", "settings_view_diagnostic_button")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Diagnostic Report").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Diagnostic Report").assertIsDisplayed()
        composeRule.onNodeWithText("Not now").performClick()
        composeRule.waitForIdle()

        // Back to Material You + Light mode, and verify Starter/Advanced mode toggle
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

        // Create a project for each template type
        for ((idx, tpl) in ProjectTemplate.entries.withIndex()) {
            composeRule.onNodeWithTag("nav_tab_projects").performClick()
            composeRule.waitForIdle()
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
        }

        // Edit and save active file
        composeRule.onNodeWithTag("code_editor_input").performTextInput("\n// edited-in-ui-test")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_file_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Saved •", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        // Recreate Activity (simulates rotation / configuration change)
        composeRule.activityRule.scenario.recreate()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("nav_tab_projects").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("nav_tab_projects").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Pocket App Studio", substring = true).fetchSemanticsNodes().isNotEmpty()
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
