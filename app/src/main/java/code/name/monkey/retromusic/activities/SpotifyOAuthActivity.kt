package code.name.monkey.retromusic.activities

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SpotifyOAuthActivity : AppCompatActivity() {
    private var handling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (handling) return
        val uri = intent.data ?: run {
            finish()
            return
        }
        handling = true
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { SpotifyOAuthService(applicationContext).handleCallback(uri) }
            }
            val message = result.fold(
                onSuccess = { account ->
                    getString(R.string.spotify_oauth_connected, account.displayName ?: account.id)
                },
                onFailure = { error ->
                    getString(R.string.spotify_oauth_error, error.message ?: getString(R.string.spotify_oauth_unknown_error))
                }
            )
            Toast.makeText(this@SpotifyOAuthActivity, message, Toast.LENGTH_LONG).show()
            finish()
        }
    }
}
