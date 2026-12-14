package com.meonjeobom.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.meonjeobom.app.ui.GuardianScreen
import com.meonjeobom.app.ui.ParentScreen
import com.meonjeobom.app.ui.RoleScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "role") {
                    composable("role") {
                        RoleScreen(
                            onParent = { nav.navigate("parent") },
                            onGuardian = { nav.navigate("guardian") }
                        )
                    }
                    composable("parent") { ParentScreen() }
                    composable("guardian") { GuardianScreen() }
                }
            }
        }
    }
}
