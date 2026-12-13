package com.leaf.hyperdragshare.codex

import android.os.Bundle
import androidx.activity.ComponentActivity

/** Brief transparent entry so Quick Settings can collapse before the top panel is used. */
class StashWindowActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StashOverlayPanel.show(applicationContext, intent.getBooleanExtra("confirm_clear", false))
        finish()
    }
}
