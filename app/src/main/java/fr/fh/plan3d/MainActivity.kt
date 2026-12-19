package fr.fh.plan3d

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import fr.fh.plan3d.ui.Plan3DApp
import fr.fh.plan3d.ui.Plan3DTheme
import fr.fh.plan3d.update.UpdateManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        UpdateManager.checkAtLaunch(this, skippedVersion = "")
        setContent {
            Plan3DTheme {
                Plan3DApp()
            }
        }
    }
}
