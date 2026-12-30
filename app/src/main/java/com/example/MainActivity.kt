package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.ui.AuthScreen
import com.example.ui.HistoryDashboardScreen
import com.example.ui.theme.MyApplicationTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val systemDark = isSystemInDarkTheme()
      var useDarkTheme by rememberSaveable { mutableStateOf(systemDark) }

      MyApplicationTheme(darkTheme = useDarkTheme) {
        PhoneHistoryApp(
          isDarkTheme = useDarkTheme,
          onToggleDarkTheme = { useDarkTheme = it },
        )
      }
    }
  }
}

@Composable
private fun PhoneHistoryApp(
  isDarkTheme: Boolean,
  onToggleDarkTheme: (Boolean) -> Unit,
) {
  val auth = Firebase.auth
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  var triedAutoSignIn by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    if (!triedAutoSignIn && auth.currentUser == null) {
      triedAutoSignIn = true
      attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        scope = scope,
        onAuthSuccess = {},
        onUnauthenticated = {},
      )
    }
  }

  val user = currentUser
  if (user == null) {
    AuthScreen(
      isDarkTheme = isDarkTheme,
      onToggleDarkTheme = onToggleDarkTheme,
      onAuthSuccess = {},
    )
  } else {
    key(user.uid) {
      HistoryDashboardScreen(
        user = user,
        isDarkTheme = isDarkTheme,
        onToggleDarkTheme = onToggleDarkTheme,
      )
    }
  }
}
