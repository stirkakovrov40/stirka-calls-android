package ru.stirkakovrov.calls

import android.telecom.Call
import android.telecom.CallScreeningService
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class IncomingCallService : CallScreeningService() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onScreenCall(details: Call.Details) {
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()

        // Не блокируем и не отклоняем вызов.
        respondToCall(details, response)

        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return

        val phone = details.handle?.schemeSpecificPart ?: return

        executor.execute {
            sendCallToCrm(phone)
        }
    }

    private fun sendCallToCrm(phone: String) {
        val prefs = getSharedPreferences("call_device", MODE_PRIVATE)
        val deviceId = prefs.getString("device_id", null) ?: return
        val deviceSecret = DeviceSecretStore.decrypt(this, prefs.getString("device_secret", null)).ifBlank { return }

        var connection: HttpURLConnection? = null

        try {
            connection = (URL("https://crm.stirkakovrov40.ru/api/calls/incoming")
                .openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 10000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("X-Call-Device-Id", deviceId)
                setRequestProperty("X-Call-Device-Secret", deviceSecret)
            }

            val body = JSONObject()
                .put("phone", phone)
                .put("sim_label", JSONObject.NULL)
                .toString()

            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }

            // Читаем ответ сервера, не записывая секреты в журнал.
            connection.responseCode
        } catch (_: Exception) {
            // Ошибка передачи не должна влиять на входящий звонок.
        } finally {
            connection?.disconnect()
        }
    }
}
