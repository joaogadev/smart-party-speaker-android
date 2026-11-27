
package br.com.smartpartyspeaker

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.UUID

class BleCupClient(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onLevel: (Int) -> Unit
) {

    companion object {

        // Mesmo nome configurado no ESP32 da caixa
        const val DEVICE_NAME = "SMART_PARTY_SPEAKER"

        // Mesmo UUID de servico do firmware
        val SERVICE_UUID: UUID = UUID.fromString(
            "12345678-1234-1234-1234-123456789abc"
        )

        // Mesma caracteristica que envia o nivel
        val LEVEL_UUID: UUID = UUID.fromString(
            "12345678-1234-1234-1234-123456789abd"
        )

        private val CCCD_UUID: UUID = UUID.fromString(
            "00002902-0000-1000-8000-00805f9b34fb"
        )
    }

    private val handler = Handler(Looper.getMainLooper())

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(
            Context.BLUETOOTH_SERVICE
        ) as BluetoothManager).adapter

    private var scanCallback: ScanCallback? = null
    private var gatt: BluetoothGatt? = null
    private var closed = false

    // =================================================
    // CONEXAO
    // =================================================

    @SuppressLint("MissingPermission")
    fun connect() {

        if (closed) return

        if (adapter?.isEnabled != true) {
            status("Ative o Bluetooth do celular.")
            return
        }

        disconnect()

        val scanner = adapter.bluetoothLeScanner ?: run {
            status("Scanner BLE indisponivel.")
            return
        }

        status("Procurando ESP32...")

        val callback = object : ScanCallback() {

            override fun onScanResult(
                callbackType: Int,
                result: ScanResult
            ) {

                if (scanCallback !== this) return

                // Nome anunciado pelo ESP32
                val nome = result.scanRecord?.deviceName

                // Identificacao adicional pelo UUID
                val servicoEncontrado =
                    result.scanRecord?.serviceUuids
                        ?.any { it.uuid == SERVICE_UUID }
                        ?: false

                if (
                    nome != DEVICE_NAME &&
                    !servicoEncontrado
                ) {
                    return
                }

                stopScan()

                status("ESP32 encontrado. Conectando...")

                try {

                    gatt = result.device.connectGatt(
                        context,
                        false,
                        gattCallback,
                        BluetoothDevice.TRANSPORT_LE
                    )

                } catch (_: SecurityException) {

                    status("Permissao Bluetooth negada.")
                }
            }

            override fun onScanFailed(errorCode: Int) {

                stopScan()

                status("Erro no scan BLE: $errorCode")
            }
        }

        scanCallback = callback

        try {

            scanner.startScan(callback)

            handler.postDelayed({

                if (scanCallback === callback) {

                    stopScan()

                    status(
                        "ESP32 nao encontrado. " +
                        "Confira o anuncio BLE."
                    )
                }

            }, 15000)

        } catch (_: SecurityException) {

            scanCallback = null

            status("Autorize o Bluetooth e tente novamente.")
        }
    }

    // =================================================
    // INTERROMPE A BUSCA
    // =================================================

    @SuppressLint("MissingPermission")
    private fun stopScan() {

        val previous = scanCallback ?: return

        scanCallback = null

        try {

            adapter?.bluetoothLeScanner
                ?.stopScan(previous)

        } catch (_: SecurityException) {
            // Permissao pode ter sido revogada.
        }
    }

    // =================================================
    // CALLBACK DE CONEXAO GATT
    // =================================================

    private val gattCallback =
        object : BluetoothGattCallback() {

            @SuppressLint("MissingPermission")
            override fun onConnectionStateChange(
                client: BluetoothGatt,
                statusCode: Int,
                state: Int
            ) {

                if (
                    statusCode == BluetoothGatt.GATT_SUCCESS &&
                    state == BluetoothProfile.STATE_CONNECTED
                ) {

                    status("ESP32 conectado. Buscando servicos...")

                    try {

                        if (!client.discoverServices()) {
                            status("Nao foi possivel buscar servicos.")
                        }

                    } catch (_: SecurityException) {

                        status("Permissao BLE insuficiente.")
                    }

                } else {

                    status(
                        "ESP32 desconectado. " +
                        "Codigo GATT: $statusCode"
                    )

                    client.close()

                    if (gatt === client) {
                        gatt = null
                    }
                }
            }

            // =========================================
            // DESCOBERTA DO SERVICO
            // =========================================

            @SuppressLint("MissingPermission")
            override fun onServicesDiscovered(
                client: BluetoothGatt,
                statusCode: Int
            ) {

                if (
                    statusCode != BluetoothGatt.GATT_SUCCESS
                ) {

                    status("Falha ao descobrir servicos.")
                    client.disconnect()
                    return
                }

                val servico = client.getService(SERVICE_UUID)

                val caracteristica =
                    servico?.getCharacteristic(LEVEL_UUID)

                if (caracteristica == null) {

                    status(
                        "Servico ou caracteristica " +
                        "do ESP32 nao encontrado."
                    )

                    client.disconnect()
                    return
                }

                if (
                    caracteristica.properties and
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY
                    == 0
                ) {

                    status("Caracteristica sem NOTIFY.")
                    client.disconnect()
                    return
                }

                // Ativa notificacoes locais
                if (
                    !client.setCharacteristicNotification(
                        caracteristica, true
                    )
                ) {

                    status("Falha ao ativar notificacoes.")
                    client.disconnect()
                    return
                }

                // Descritor CCCD
                val descriptor =
                    caracteristica.getDescriptor(CCCD_UUID)

                if (descriptor == null) {

                    status("Descritor CCCD nao encontrado.")
                    client.disconnect()
                    return
                }

                // Habilita notificacoes no ESP32
                val iniciado =
                    if (Build.VERSION.SDK_INT >= 33) {

                        client.writeDescriptor(
                            descriptor,
                            BluetoothGattDescriptor
                                .ENABLE_NOTIFICATION_VALUE
                        ) == BluetoothGatt.GATT_SUCCESS

                    } else {

                        @Suppress("DEPRECATION")
                        descriptor.value =
                            BluetoothGattDescriptor
                                .ENABLE_NOTIFICATION_VALUE

                        @Suppress("DEPRECATION")
                        client.writeDescriptor(descriptor)
                    }

                if (!iniciado) {

                    status("Falha ao registrar NOTIFY.")
                }
            }

            // =========================================
            // RESULTADO DA CONFIGURACAO NOTIFY
            // =========================================

            override fun onDescriptorWrite(
                client: BluetoothGatt,
                descriptor: BluetoothGattDescriptor,
                statusCode: Int
            ) {

                if (descriptor.uuid == CCCD_UUID) {

                    if (
                        statusCode ==
                        BluetoothGatt.GATT_SUCCESS
                    ) {

                        status(
                            "Copo conectado! " +
                            "Aguardando nivel..."
                        )

                    } else {

                        status(
                            "Erro ao receber notificacoes."
                        )
                    }
                }
            }

            // =========================================
            // ANDROID 13+
            // =========================================

            override fun onCharacteristicChanged(
                client: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {

                if (characteristic.uuid == LEVEL_UUID) {
                    receive(value)
                }
            }

            // =========================================
            // ANDROID ANTIGO
            // =========================================

            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(
                client: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {

                if (
                    Build.VERSION.SDK_INT < 33 &&
                    characteristic.uuid == LEVEL_UUID
                ) {

                    receive(characteristic.value ?: return)
                }
            }
        }

    // =================================================
    // INTERPRETA O NIVEL RECEBIDO
    // =================================================

    private fun receive(bytes: ByteArray) {

        // O ESP32 envia texto:
        // "20" -> bytes 0x32 0x30
        // "100" -> bytes 0x31 0x30 0x30

        val texto = bytes.toString(Charsets.UTF_8).trim()

        val nivel = texto.toIntOrNull() ?: return

        if (nivel !in 0..100) return

        handler.post {

            if (!closed) {
                onLevel(nivel)
            }
        }
    }

    // =================================================
    // ATUALIZA STATUS NA INTERFACE
    // =================================================

    private fun status(message: String) {

        handler.post {

            if (!closed) {
                onStatus(message)
            }
        }
    }

    // =================================================
    // DESCONEXAO
    // =================================================

    @SuppressLint("MissingPermission")
    fun disconnect() {

        stopScan()

        val previous = gatt

        gatt = null

        try {

            previous?.disconnect()
            previous?.close()

        } catch (_: SecurityException) {

            previous?.close()
        }
    }

    fun close() {

        closed = true
        disconnect()
    }
}

