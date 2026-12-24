package com.myagkov.whenthen.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.myagkov.whenthen.R
import com.myagkov.whenthen.tr

data class Device(
    val address: String,
    val name: String,
    val kind: String,
    @DrawableRes val icon: Int,
    val connected: Boolean,
)

/** Чого бракує, щоб дізнаватися назву мережі Wi-Fi у фоні. */
enum class WifiStep { READY, LOCATION, BACKGROUND, TURN_ON }

object Permissions {
    fun wifiStep(context: Context): WifiStep = when {
        !granted(context, Manifest.permission.ACCESS_FINE_LOCATION) -> WifiStep.LOCATION
        Build.VERSION.SDK_INT >= 29 &&
            !granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> WifiStep.BACKGROUND
        !LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)) ->
            WifiStep.TURN_ON
        else -> WifiStep.READY
    }

    fun batteryUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    @SuppressLint("BatteryLife")
    fun requestBattery(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        )
    }

    /** До Android 12 окремого дозволу на Bluetooth-пристрої не було. */
    fun bluetooth(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || granted(context, Manifest.permission.BLUETOOTH_CONNECT)

    fun missing(context: Context): List<String> = buildList {
        if (!bluetooth(context)) add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33 && !granted(context, Manifest.permission.POST_NOTIFICATIONS)) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Після двох відмов Android більше не показує запит, лишаються тільки налаштування. */
    fun blocked(context: Context, permission: String): Boolean {
        val activity = context.activity() ?: return false
        return !granted(context, permission) &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    fun openAppSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
    }

    fun openNotificationSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }

    private fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun Context.activity(): Activity? {
        var current: Context? = this
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}

object Devices {
    fun bluetoothOn(context: Context): Boolean =
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    /** Пристрої, з якими телефон уже створив пару. Потрібен дозвіл на Bluetooth. */
    @SuppressLint("MissingPermission")
    fun paired(context: Context): List<Device> {
        if (!Permissions.bluetooth(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return adapter.bondedDevices.orEmpty().map { device ->
            val (kind, icon) = kind(device.bluetoothClass)
            Device(
                address = device.address,
                name = device.alias() ?: device.address,
                kind = kind,
                icon = icon,
                connected = isConnected(device),
            )
        }.sortedWith(compareByDescending<Device> { it.connected }.thenBy { it.name.lowercase() })
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.alias(): String? =
        (if (Build.VERSION.SDK_INT >= 30) alias else null) ?: name

    /** Публічного методу немає. Якщо недоступний, просто не показуємо позначку. */
    private fun isConnected(device: BluetoothDevice): Boolean = runCatching {
        BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean
    }.getOrDefault(false)

    private fun kind(type: BluetoothClass?): Pair<String, Int> = when (type?.deviceClass) {
        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> tr(R.string.kind_car) to R.drawable.ic_car
        BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
        BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> tr(R.string.kind_headphones) to R.drawable.ic_headphones
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> tr(R.string.kind_speaker) to R.drawable.ic_speaker
        else -> if (type?.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE) {
            tr(R.string.kind_watch) to R.drawable.ic_watch
        } else {
            tr(R.string.kind_other) to R.drawable.ic_bluetooth
        }
    }
}
