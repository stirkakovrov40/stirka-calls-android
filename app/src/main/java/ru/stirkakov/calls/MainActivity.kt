package ru.stirkakov.calls

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var deviceId: EditText
    private lateinit var deviceSecret: EditText
    private lateinit var status: TextView
    private lateinit var diagnostics: TextView
    private lateinit var contactsPermissionStatus: TextView

    private companion object {
        const val REQUEST_SCREENING_ROLE = 100
        const val REQUEST_CONTACTS_PERMISSION = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("call_device", MODE_PRIVATE)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }

        fun addView(view: android.view.View) {
            layout.addView(
                view,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 20 }
            )
        }

        addView(TextView(this).apply {
            text = "Стирка ковров — входящие звонки"
            textSize = 22f
        })

        addView(TextView(this).apply {
            text = "Введите данные устройства, полученные при регистрации в CRM."
            textSize = 16f
        })

        deviceId = EditText(this).apply {
            hint = "DEVICE ID"
            setSingleLine(true)
            setText(prefs.getString("device_id", ""))
        }
        addView(deviceId)

        deviceSecret = EditText(this).apply {
            hint = "DEVICE SECRET"
            setSingleLine(true)
            inputType = 129
            setText(DeviceSecretStore.decrypt(this@MainActivity, prefs.getString("device_secret", null)))
        }
        addView(deviceSecret)

        addView(Button(this).apply {
            text = "Сохранить данные"
            setOnClickListener {
                val id = deviceId.text.toString().trim()
                val secret = deviceSecret.text.toString().trim()

                if (id.isBlank() || secret.isBlank()) {
                    status.text = "Заполните оба поля."
                } else {
                    try {
                        prefs.edit()
                            .putString("device_id", id)
                            .putString("device_secret", DeviceSecretStore.encrypt(this@MainActivity, secret))
                            .apply()
                        status.text = "Данные сохранены на телефоне."
                    } catch (_: Exception) {
                        status.text = "Не удалось безопасно сохранить секрет. Повторите попытку."
                    }
                }
            }
        })

        addView(Button(this).apply {
            text = "Включить обработку звонков"
            setOnClickListener {
                val roleManager = getSystemService(RoleManager::class.java)

                if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                    status.text = "На этом телефоне роль обработки звонков недоступна."
                } else if (roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                    status.text = "Обработка звонков уже включена."
                    requestContactsForScreening()
                } else {
                    startActivityForResult(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
                        REQUEST_SCREENING_ROLE
                    )
                }
            }
        })

        addView(Button(this).apply {
            text = "Разрешить обработку звонков из контактов"
            setOnClickListener { requestContactsForScreening() }
        })

        contactsPermissionStatus = TextView(this).apply {
            textSize = 14f
        }
        addView(contactsPermissionStatus)

        status = TextView(this).apply {
            text = "Ожидание настройки."
            textSize = 16f
        }
        addView(status)

        diagnostics = TextView(this).apply {
            textSize = 14f
        }
        addView(diagnostics)

        setContentView(ScrollView(this).apply { addView(layout) })
        refreshDiagnostics()
        refreshContactsPermissionStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::diagnostics.isInitialized) refreshDiagnostics()
        if (::contactsPermissionStatus.isInitialized) refreshContactsPermissionStatus()
    }

    private fun refreshDiagnostics() {
        val prefs = getSharedPreferences("call_device", MODE_PRIVATE)
        val result = prefs.getString("last_send_status", "Входящих звонков ещё не зафиксировано")
        val timestamp = prefs.getLong("last_send_time", 0L)
        val timeText = if (timestamp > 0L) {
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
        } else {
            "—"
        }
        val receivedTimestamp = prefs.getLong("last_screened_call_time", 0L)
        val receivedText = if (receivedTimestamp > 0L) {
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(receivedTimestamp))
        } else {
            "—"
        }
        diagnostics.text = "Последний вызов, полученный от Android: $receivedText\nПоследняя проверка передачи: $result\nВремя: $timeText"
    }

    private fun contactsPermissionGranted(): Boolean =
        checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun refreshContactsPermissionStatus() {
        contactsPermissionStatus.text = if (contactsPermissionGranted()) {
            "Звонки с сохранённых номеров: разрешены."
        } else {
            "Звонки с сохранённых номеров: Android может не передавать их в CRM. Разрешите доступ к контактам; приложение не читает и не отправляет список контактов."
        }
    }

    private fun requestContactsForScreening() {
        if (!contactsPermissionGranted()) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQUEST_CONTACTS_PERMISSION)
        } else {
            refreshContactsPermissionStatus()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CONTACTS_PERMISSION) {
            refreshContactsPermissionStatus()
            if (!contactsPermissionGranted()) {
                status.text = "Доступ к контактам не предоставлен. Его можно включить в настройках Android."
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SCREENING_ROLE) {
            status.text = if (resultCode == RESULT_OK) {
                "Обработка звонков разрешена."
            } else {
                "Разрешение не предоставлено."
            }
            if (resultCode == RESULT_OK) requestContactsForScreening()
        }
    }
}
