// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.navigation

import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiObject2
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment

object NavigationSnackbar {

    fun isShown(): Boolean = TestEnvironment.uiDevice.hasObject(backSelector())

    fun awaitShown(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the Navigation History snackbar is shown", timeoutMs) { isShown() }
    }

    fun awaitGone(timeoutMs: Long = Await.DEFAULT_TIMEOUT_MS) {
        Await.until("the Navigation History snackbar is gone", timeoutMs) { !isShown() }
    }

    fun isBackEnabled(): Boolean = find(backSelector(), "Jump Back").isEnabled

    fun isForwardEnabled(): Boolean = find(forwardSelector(), "Jump Forward").isEnabled

    fun isListEnabled(): Boolean = find(listSelector(), "Navigation History").isEnabled

    fun tapBack() {
        find(backSelector(), "Jump Back").click()
        TestEnvironment.waitForIdleSync()
    }

    fun tapForward() {
        find(forwardSelector(), "Jump Forward").click()
        TestEnvironment.waitForIdleSync()
    }

    fun tapList() {
        find(listSelector(), "Navigation History").click()
        TestEnvironment.waitForIdleSync()
        awaitGone()
    }

    fun close() {
        if (!isShown()) {
            return
        }
        find(closeSelector(), "Close").click()
        awaitGone()
    }

    private fun find(selector: BySelector, name: String): UiObject2 =
        TestEnvironment.uiDevice.findObject(selector)
            ?: throw ConditionTimeoutException("The Navigation History snackbar shows no \"$name\" button")

    private fun backSelector(): BySelector = byDescription(R.string.jump_back)

    private fun forwardSelector(): BySelector = byDescription(R.string.jump_forward)

    private fun closeSelector(): BySelector = byDescription(R.string.close)

    private fun listSelector(): BySelector =
        By.text(TestEnvironment.appString(R.string.navigation_history)).clazz(BUTTON_CLASS).pkg(TestEnvironment.targetPackage)

    private fun byDescription(resId: Int): BySelector =
        By.desc(TestEnvironment.appString(resId)).clazz(BUTTON_CLASS).pkg(TestEnvironment.targetPackage)

    private const val BUTTON_CLASS = "android.widget.Button"
}
