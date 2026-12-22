package com.boox.day

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.boox.day.export.ObsidianSync
import com.boox.day.ui.components.EinkPrimaryButton
import com.boox.day.ui.theme.EInkTheme
import com.boox.day.vault.VaultSettingsStore
import kotlinx.coroutines.delay

/**
 * Opened by Obsidian's Advanced URI plugin once LiveSync's sync command has run
 * (`booxday-obsidian://synced`, Dec 2026). Like [OpenRouterConnectActivity], its own screen: MainActivity's
 * standard launch mode would start a second main screen inside Obsidian's task. Notes the time and
 * brings the running app back, when BooxDay was waiting for it (Obsidian reopened after Android
 * killed it runs the old link again; then nothing happens and the user stays in Obsidian).
 *
 * LiveSync's "Sync now" can return before the replication is done, and Obsidian stops once it is in
 * the background. So BooxDay comes back only after [com.boox.day.vault.VaultSettings.liveSyncWaitSeconds]:
 * meanwhile this small window floats over Obsidian, which stays visible behind it and goes on syncing.
 */
class ObsidianSyncedActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!ObsidianSync.reportedBack(applicationContext)) {
            finish()
            return
        }
        setFinishOnTouchOutside(false)
        val wait = VaultSettingsStore.read(applicationContext).liveSyncWaitSeconds.coerceIn(0, 120)
        if (wait == 0) {
            backToBooxDay()
            return
        }
        setContent {
            var left by remember { mutableStateOf(wait) }
            LaunchedEffect(Unit) {
                while (left > 0) {
                    delay(1_000L)
                    left--
                }
                backToBooxDay()
            }
            Column(
                modifier = Modifier.background(Color.White).padding(24.dp).widthIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Obsidian is finishing the sync…", fontSize = EInkTheme.Typography.bodyLarge, color = Color.Black)
                Text("Back to BooxDay in $left s", fontSize = EInkTheme.Typography.bodyMedium, color = Color.Black)
                EinkPrimaryButton(text = "Back Now", onClick = ::backToBooxDay, width = 160.dp)
            }
        }
    }

    @OptIn(ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
    private fun backToBooxDay() {
        if (isFinishing) return
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        )
        finish()
    }
}
