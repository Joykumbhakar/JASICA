package com.bristi.controller

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothSocket
import android.os.Build
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors

object JasicaBluetoothManager {
    private const val TAG = "JasicaBluetooth"

    // Dedicated single-thread executor preserves command ordering and avoids spawning a Thread per command.
    private val commandExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "JasicaBtCommand").apply { isDaemon = true }
    }

    // Classic Connection State
    @Volatile var classicSocket: BluetoothSocket? = null
    @Volatile var classicOutStream: OutputStream? = null
    @Volatile var classicInStream: InputStream? = null
    @Volatile var isClassicConnected = false

    // BLE Connection State
    @Volatile var bluetoothGatt: BluetoothGatt? = null
    @Volatile var bleWriteChar: BluetoothGattCharacteristic? = null
    @Volatile var isBleConnected = false

    // State
    var isBtConnected = mutableStateOf(false)
    var connectedDeviceName = mutableStateOf<String?>(null)
    var connectedDeviceAddress = mutableStateOf<String?>(null)

    // Global Device States
    val deviceStates = mutableStateMapOf<String, Boolean>()

    fun sendRawCommand(command: String) {
        commandExecutor.execute {
            val payload = "$command\n".toByteArray(Charsets.UTF_8)
            val classicOut = classicOutStream
            val gatt = bluetoothGatt
            val writeChar = bleWriteChar

            if (isClassicConnected && classicOut != null) {
                try {
                    classicOut.write(payload)
                    classicOut.flush()
                } catch (e: IOException) {
                    Log.e(TAG, "Classic Bluetooth write failed: ${e.message}")
                    disconnectClassic()
                }
            } else if (isBleConnected && gatt != null && writeChar != null) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeCharacteristic(
                            writeChar,
                            payload,
                            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        writeChar.value = payload
                        @Suppress("DEPRECATION")
                        gatt.writeCharacteristic(writeChar)
                    }
                } catch (e: SecurityException) {
                    Log.e(TAG, "BLE SecurityException: ${e.message}")
                } catch (e: Exception) {
                    Log.e(TAG, "BLE write failed: ${e.message}")
                    disconnectBle()
                }
            } else {
                Log.w(TAG, "Command dropped (not connected): $command")
            }
        }
    }

    private fun disconnectClassic() {
        isClassicConnected = false
        isBtConnected.value = isBleConnected
        try {
            classicSocket?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Error closing Classic socket: ${e.message}")
        } finally {
            classicSocket = null
            classicOutStream = null
            classicInStream = null
        }
    }

    private fun disconnectBle() {
        isBleConnected = false
        isBtConnected.value = isClassicConnected
        try {
            bluetoothGatt?.disconnect()
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException disconnecting BLE: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "Error disconnecting BLE: ${e.message}")
        } finally {
            bluetoothGatt = null
            bleWriteChar = null
        }
    }
}
