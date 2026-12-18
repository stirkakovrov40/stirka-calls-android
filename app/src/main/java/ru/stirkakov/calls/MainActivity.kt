package ru.stirkakov.calls

import android.app.Activity
import android.app.role.RoleManager
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var deviceId: EditText
    private lateinit var deviceSecret: EditText
    private lateinit var status: TextView
    private lateinit var diagnostics: TextView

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
                } else {
                    startActivityForResult(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),
                        100
                    )
                }
            }
        })

        status = TextView(this).apply {
            text = "Ожидание настройки."
            textSize = 16f
        }
        addView(status)

        diagnostics = TextView(this).apply {
            textSize = 14f
        }
        addView(diagnostics)

        setContentView(layout)
        refreshDiagnostics()
    }

    override fun onResume() {
        super.onResume()
        if (::diagnostics.isInitialized) refreshDiagnostics()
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
        diagnostics.text = "Последняя проверка передачи: $result\nВремя: $timeText"
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100) {
            status.text = if (resultCode == RESULT_OK) {
                "Обработка звонков разрешена."
            } else {
                "Разрешение не предоставлено."
            }
        }
    }
}
