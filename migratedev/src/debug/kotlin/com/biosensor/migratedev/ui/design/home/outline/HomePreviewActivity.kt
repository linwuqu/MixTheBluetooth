package com.biosensor.migratedev.ui.design.home.outline

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.biosensor.migratedev.ui.design.home.fixture.HomeFixtures
import com.biosensor.migratedev.ui.design.token.MigrateDevTheme

class HomePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val code = intent.getStringExtra(EXTRA_STATE).orEmpty()
        setContent {
            MigrateDevTheme {
                val state = remember { HomeFixtures.byCode(code) }
                HomeScreen(state = state, modifier = Modifier.fillMaxSize())
            }
        }
    }

    companion object {
        const val EXTRA_STATE = "state"

        fun intent(context: Context, code: String): Intent =
            Intent(context, HomePreviewActivity::class.java).putExtra(EXTRA_STATE, code)
    }
}
