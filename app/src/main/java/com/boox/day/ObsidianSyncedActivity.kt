package com.boox.day

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.ExperimentalComposeUiApi
import com.boox.day.export.ObsidianSync

/**
 * Opened by Obsidian's Advanced URI plugin once LiveSync's sync command has run
 * (`booxday-obsidian://synced`, Dec 2026). Like [OpenRouterConnectActivity], its own screen: MainActivity's
 * standard launch mode would start a second main screen inside Obsidian's task. Notes the time and
 * brings the running app back, when BooxDay was waiting for it (Dec 2026: Obsidian reopened after
 * Android killed it runs the old link again; then nothing happens and the user stays in Obsidian).
 */
class ObsidianSyncedActivity : ComponentActivity() {

    @OptIn(ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ObsidianSync.reportedBack(applicationContext)) {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        }
        finish()
    }
}
