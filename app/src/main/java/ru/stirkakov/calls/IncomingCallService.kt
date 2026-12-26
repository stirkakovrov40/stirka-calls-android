package ru.stirkakov.calls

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

        // Track the callback independently of network success, without storing the caller's number.
        getSharedPreferences("call_device", MODE_PRIVATE).edit()
            .putLong("last_screened_call_time", System.currentTimeMillis())
            .apply()

        val phone = details.handle?.schemeSpecificPart
        if (phone.isNullOrBlank()) {
            saveDiagnostic("Не удалось определить номер входящего вызова")
            return
        }

        executor.execute {
            sendCallToCrm(phone)
        }
    }

    private fun saveDiagnostic(message: String) {
        getSharedPreferences("call_device", MODE_PRIVATE).edit()
            .putString("last_send_status", message)
            .putLong("last_send_time", System.currentTimeMillis())
            .apply()
    }

    private fun sendCallToCrm(phone: String) {
        val prefs = getSharedPreferences("call_device", MODE_PRIVATE)
        val deviceId = prefs.getString("device_id", null)
        if (deviceId.isNullOrBlank()) {
            saveDiagnostic("Не сохранён DEVICE ID")
            return
        }

        val encryptedSecret = prefs.getString("device_secret", null)
        val deviceSecret = try {
            DeviceSecretStore.decrypt(this, encryptedSecret)
        } catch (_: Exception) {
            saveDiagnostic("Не удалось прочитать DEVICE SECRET")
            return
        }
        if (deviceSecret.isBlank()) {
            saveDiagnostic("Не сохранён DEVICE SECRET")
            return
        }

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

            val code = connection.responseCode
            saveDiagnostic("Ответ CRM: HTTP $code")
        } catch (e: Exception) {
            saveDiagnostic("Ошибка отправки: ${e.javaClass.simpleName}")
        } finally {
            connection?.disconnect()
        }
    }
}
