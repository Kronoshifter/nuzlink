package com.kronos.nuzlink

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kronos.nuzlink.navigation.NuzlinkNavigation
import com.kronos.nuzlink.ui.theme.NuzlinkTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent { NuzlinkTheme { NuzlinkNavigation() } }
  }
}
