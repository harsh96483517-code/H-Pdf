// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.rules

import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class RealScanDefault

class ScannerOffRule : TestWatcher() {

    override fun starting(description: Description) {
        if (optedOut(description)) return
        SettingsSeeder.keepScanningOff()
    }

    private fun optedOut(description: Description): Boolean =
        listOf(RealScanDefault::class.java, RealOnboarding::class.java).any {
            description.getAnnotation(it) != null || description.testClass?.getAnnotation(it) != null
        }
}
