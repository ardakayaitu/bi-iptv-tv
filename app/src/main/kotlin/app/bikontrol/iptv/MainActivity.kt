package app.bikontrol.iptv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bikontrol.iptv.data.IptvDatabase
import app.bikontrol.iptv.data.IptvSource
import app.bikontrol.iptv.data.QrSetupServer
import app.bikontrol.iptv.ui.BiIptvApp
import app.bikontrol.iptv.ui.BiIptvTheme

class MainActivity : ComponentActivity() {

    private lateinit var db: IptvDatabase
    private lateinit var qrServer: QrSetupServer
    private var incomingSource by mutableStateOf<IptvSource?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = IptvDatabase(applicationContext)

        qrServer = QrSetupServer(
            port = 8899,
            onSourceAdded = { src ->
                runOnUiThread { incomingSource = src }
            },
            onSubdlKeyAdded = { key ->
                runOnUiThread {
                    val cur = db.getPrefs()
                    db.savePrefs(cur.copy(subdlApiKey = key))
                }
            },
        )
        qrServer.start()

        setContent {
            BiIptvTheme {
                BiIptvApp(
                    db = db,
                    qrUrl = qrServer.url,
                    incomingSource = incomingSource,
                    onClearIncomingSource = { incomingSource = null },
                    onPlaybackActiveChange = { active ->
                        if (active) {
                            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        qrServer.stop()
        super.onDestroy()
    }
}
