package dev.lb.midiplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.lb.midiplayer.ui.navigation.MidiPlayerApp
import dev.lb.midiplayer.ui.theme.MidiPlayerForPracticeTheme
import dev.lb.midiplayer.ui.viewmodel.PlayerViewModel

class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels {
        PlayerViewModel.provideFactory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MidiPlayerForPracticeTheme {
                MidiPlayerApp(viewModel = playerViewModel)
            }
        }
    }
}
