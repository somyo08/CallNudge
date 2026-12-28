package io.github.somyo08.callnudge

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings

/** What the app cannot do, privacy, and with [LICENCES] the licences of the software in it. */
class AboutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(LICENCES, false)) {
            setTitle(R.string.licences)
            AboutScreens.licences(this)
        } else AboutScreens.about(this, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
            openSettings = { startActivity(appSettings(this)) },
            openLicences = { startActivity(Intent(this, AboutActivity::class.java).putExtra(LICENCES, true)) })
    }

    override fun onPause() { Motion.finishAll(); super.onPause() }

    companion object {
        private const val LICENCES = "licences"

        /** Android's page about this app, with its permissions. */
        fun appSettings(c: Context) =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
    }
}
