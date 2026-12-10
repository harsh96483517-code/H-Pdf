// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.about

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.linkIntent
import com.gitlab.mudlej.MjPdfReader.core.io.navIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.copyToClipboard
import com.gitlab.mudlej.MjPdfReader.core.ui.setupScreenChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.updateListGroupPositions
import com.gitlab.mudlej.MjPdfReader.databinding.AboutRowItemBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityAboutBinding
import com.gitlab.mudlej.MjPdfReader.ui.intro.MainIntroActivity
import com.google.android.material.snackbar.Snackbar

class AboutActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAboutBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreenChrome()
        bindHeader()
        bindRows()
    }

    private fun bindHeader() {
        val version = versionText()
        binding.versionChip.text = version
        binding.versionChip.setOnClickListener {
            copyToClipboard(this, getString(R.string.mj_app_name), version)
            AppSnackbar.make(binding.root, getString(R.string.copied), Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun bindRows() {
        bindRow(binding.whatsNewRow, R.drawable.log_icon, R.string.whats_new_title, opensPage = true) {
            startActivity(navIntent(applicationContext, WhatsNewActivity::class.java))
        }
        bindRow(binding.appFeaturesRow, R.drawable.ic_awesome, R.string.features_title, opensPage = true) {
            startActivity(navIntent(applicationContext, AppFeaturesActivity::class.java))
        }
        bindRow(binding.replayIntroRow, R.drawable.replay_icon, R.string.intro, opensPage = true) {
            startActivity(navIntent(applicationContext, MainIntroActivity::class.java))
        }
        bindRow(binding.privacyRow, R.drawable.privacy_icon, R.string.privacy) {
            PrivacyInfoDialog().show(supportFragmentManager, PrivacyInfoDialog.TAG)
        }
        bindRow(binding.licenseRow, R.drawable.license_icon, R.string.myLicense) {
            openLink(LICENSE_URL)
        }
        binding.sourceCodeRow.root.visibility = View.GONE
        binding.reportIssueRow.root.visibility = View.GONE
        bindRow(binding.librariesRow, R.drawable.lib_icon, R.string.libs) {
            OpenSourceLibrariesDialog().show(supportFragmentManager, OpenSourceLibrariesDialog.TAG)
        }
        binding.discoverRows.updateListGroupPositions()
        binding.openSourceRows.updateListGroupPositions()
    }

    private fun bindRow(
        row: AboutRowItemBinding,
        @DrawableRes iconRes: Int,
        @StringRes titleRes: Int,
        subtitle: String? = null,
        opensPage: Boolean = false,
        onClick: () -> Unit,
    ) {
        row.rowIcon.setImageResource(iconRes)
        row.rowTitle.setText(titleRes)
        if (subtitle != null) {
            row.rowSubtitle.text = subtitle
            row.rowSubtitle.visibility = View.VISIBLE
        }
        row.rowChevron.isVisible = opensPage
        row.root.setOnClickListener { onClick() }
    }

    private fun versionText(): String {
        val suffix = if (BuildConfig.DEBUG) "-debug" else ""
        return "Version ${BuildConfig.VERSION_NAME}$suffix"
    }

    private fun openLink(url: String) {
        try {
            startActivity(linkIntent(url))
        } catch (e: ActivityNotFoundException) {
            AppSnackbar.make(binding.root, url, Snackbar.LENGTH_SHORT).show()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
    }
}
