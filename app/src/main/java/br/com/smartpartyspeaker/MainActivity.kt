package br.com.smartpartyspeaker

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Uma tela: conectar o copo, escolher música e acompanhar o volume. */
class MainActivity : Activity() {
    private lateinit var ble: BleCupClient
    private lateinit var music: MusicController
    private lateinit var connectionStatus: TextView
    private lateinit var musicStatus: TextView
    private lateinit var levelLabel: TextView
    private lateinit var testBar: SeekBar
    private var lastLevel = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        music = MusicController(this) { musicStatus.text = it }
        ble = BleCupClient(this, { connectionStatus.text = it }, ::onCupLevel)
        showScreen()
    }

    private fun showScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.dp, 24.dp, 24.dp, 24.dp)
        }
        val scroller = android.widget.ScrollView(this).apply {
            addView(content)
            setBackgroundColor(0xfff6f7fb.toInt())
        }
        setContentView(scroller)

        content.addView(label("Smart Party Speaker", 26f))
        content.addView(label("Conecte a JBL ao Bluetooth do celular. Depois escolha uma música.", 16f))
        connectionStatus = label("ESP32 desconectado.", 16f).also(content::addView)
        content.addView(button("Conectar ao ESP32") { requestBluetoothAndConnect() })

        content.addView(label("Música", 21f))
        musicStatus = label("Nenhum arquivo selecionado.", 16f).also(content::addView)
        content.addView(button("Escolher arquivo de áudio") { chooseAudio() })
        content.addView(button("Reproduzir / Pausar") { music.toggle() })

        content.addView(label("Nível do copo", 21f))
        levelLabel = label("100% (inicial)", 20f).also(content::addView)
        content.addView(label("Teste manual: mova a barra para conferir o volume sem o ESP32.", 14f))
        testBar = SeekBar(this).apply {
            max = 100
            progress = 100
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                    if (fromUser) onCupLevel(value)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        content.addView(testBar)
        content.addView(label("0% pausa · 1–100% ajusta o volume · reabastecer retoma se o copo pausou.", 14f))
    }

    private fun label(text: String, size: Float) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(0xff202431.toInt())
        setPadding(0, 10.dp, 0, 10.dp)
    }

    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private val Int.dp get() = (this * resources.displayMetrics.density).toInt()

    private fun onCupLevel(value: Int) {
        if (value !in 0..100) return
        lastLevel = value
        levelLabel.text = "$value%"
        if (testBar.progress != value) testBar.progress = value
        music.updateLevel(value)
    }

    private fun requestBluetoothAndConnect() {
        val permissions = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) ble.connect()
        else requestPermissions(missing.toTypedArray(), REQUEST_BLUETOOTH)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BLUETOOTH) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                ble.connect()
            } else {
                connectionStatus.text = "Permissão Bluetooth necessária para ler o copo."
            }
        }
    }

    private fun chooseAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, REQUEST_AUDIO)
    }

    @Deprecated("Usado para manter o projeto sem dependências externas de interface")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_AUDIO && resultCode == RESULT_OK) {
            data?.data?.let(music::select)
        }
    }

    override fun onDestroy() {
        ble.close()
        music.close()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_BLUETOOTH = 1
        private const val REQUEST_AUDIO = 2
    }
}
