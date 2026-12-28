package com.example.pillreminder.data

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class BackupPayload(
    val pills: List<Pill>,
    val logs: List<DoseLog>,
    val exportedAt: Long
)

data class BackupImportResult(
    val pillsAdded: Int,
    val pillsUpdated: Int,
    val logsAdded: Int
)

/**
 * Serialises and encrypts a local Pill Reminder backup. Plain backups are JSON; when a password
 * is supplied the payload is encrypted with AES-256-GCM using a PBKDF2-SHA256 derived key and
 * authenticated so tampering or a wrong password is rejected before any data is imported.
 */
object BackupCodec {
    const val FORMAT = "pillreminder-backup"
    const val VERSION = 1
    private const val KDF_ITERATIONS = 100_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12

    fun encode(
        pills: List<Pill>,
        logs: List<DoseLog>,
        password: String?,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val payload = payloadToJson(pills, logs, exportedAt)
        val envelope = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
        if (password.isNullOrEmpty()) {
            envelope.put("encrypted", false)
            envelope.put("payload", payload)
        } else {
            val random = SecureRandom()
            val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            val key = deriveKey(password, salt, KDF_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val ciphertext = cipher.doFinal(payload.toString().toByteArray(StandardCharsets.UTF_8))
            envelope
                .put("encrypted", true)
                .put("cipher", "AES-256-GCM")
                .put("kdf", "PBKDF2WithHmacSHA256")
                .put("iterations", KDF_ITERATIONS)
                .put("salt", Base64.getEncoder().encodeToString(salt))
                .put("iv", Base64.getEncoder().encodeToString(iv))
                .put("data", Base64.getEncoder().encodeToString(ciphertext))
        }
        return envelope.toString(2)
    }

    fun decode(text: String, password: String?): BackupPayload {
        val envelope = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw BackupException("This is not a valid Pill Reminder backup file.", e)
        }
        if (envelope.optString("format") != FORMAT) {
            throw BackupException("This file is not a Pill Reminder backup.")
        }
        val version = envelope.optInt("version", 0)
        if (version > VERSION || version <= 0) {
            throw BackupException("Unsupported backup version ($version).")
        }
        val payloadJson = if (envelope.optBoolean("encrypted", false)) {
            if (password.isNullOrEmpty()) {
                throw BackupException("This backup is password-protected. Enter its password.")
            }
            decryptPayload(envelope, password)
        } else {
            envelope.optJSONObject("payload")
                ?: throw BackupException("The backup is missing its data.")
        }
        return parsePayload(payloadJson)
    }

    private fun decryptPayload(envelope: JSONObject, password: String): JSONObject {
        return try {
            val salt = Base64.getDecoder().decode(envelope.getString("salt"))
            val iv = Base64.getDecoder().decode(envelope.getString("iv"))
            val data = Base64.getDecoder().decode(envelope.getString("data"))
            val iterations = envelope.optInt("iterations", KDF_ITERATIONS)
            val key = deriveKey(password, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(data).toString(StandardCharsets.UTF_8)
            JSONObject(plain)
        } catch (e: Exception) {
            throw BackupException("Incorrect password or corrupted backup file.", e)
        }
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    private fun payloadToJson(pills: List<Pill>, logs: List<DoseLog>, exportedAt: Long): JSONObject {
        val pillArray = JSONArray()
        pills.forEach { pill ->
            pillArray.put(
                JSONObject()
                    .put("id", pill.id)
                    .put("name", pill.name)
                    .put("dosage", pill.dosage)
                    .put("category", pill.category)
                    .put("hour", pill.hour)
                    .put("minute", pill.minute)
                    .put("daysOfWeek", pill.daysOfWeek)
                    .put("asNeeded", pill.asNeeded)
                    .put("stock", pill.stock)
                    .put("lowStockThreshold", pill.lowStockThreshold)
                    .put("notes", pill.notes)
                    .put("createdAt", pill.createdAt)
                    .put("timesCsv", pill.timesCsv)
            )
        }
        val logArray = JSONArray()
        logs.forEach { log ->
            logArray.put(
                JSONObject()
                    .put("id", log.id)
                    .put("pillId", log.pillId)
                    .put("pillName", log.pillName)
                    .put("dosage", log.dosage)
                    .put("dateKey", log.dateKey)
                    .put("scheduledAt", log.scheduledAt)
                    .put("loggedAt", log.loggedAt)
                    .put("status", log.status)
                    .put("stockAdjusted", log.stockAdjusted)
                    .put("slotKey", log.slotKey)
            )
        }
        return JSONObject()
            .put("exportedAt", exportedAt)
            .put("pills", pillArray)
            .put("logs", logArray)
    }

    private fun parsePayload(json: JSONObject): BackupPayload {
        val pillsJson = json.optJSONArray("pills") ?: JSONArray()
        val logsJson = json.optJSONArray("logs") ?: JSONArray()
        val pills = buildList {
            for (i in 0 until pillsJson.length()) {
                val item = pillsJson.getJSONObject(i)
                val name = item.optString("name").trim()
                if (name.isEmpty()) continue
                add(
                    Pill(
                        id = item.optLong("id", 0L),
                        name = name,
                        dosage = item.optString("dosage"),
                        category = item.optString("category", "Morning"),
                        hour = item.optInt("hour", 8).coerceIn(0, 23),
                        minute = item.optInt("minute", 0).coerceIn(0, 59),
                        daysOfWeek = item.optInt("daysOfWeek", 0b1111111),
                        asNeeded = item.optBoolean("asNeeded", false),
                        stock = item.optInt("stock", 0).coerceAtLeast(0),
                        lowStockThreshold = item.optInt("lowStockThreshold", 5).coerceAtLeast(0),
                        notes = item.optString("notes"),
                        createdAt = item.optLong("createdAt", 0L),
                        timesCsv = item.optString("timesCsv", "")
                    )
                )
            }
        }
        val pillsById = pills.associateBy { it.id }
        val logs = buildList {
            for (i in 0 until logsJson.length()) {
                val item = logsJson.getJSONObject(i)
                val status = item.optString("status")
                if (status != DoseLog.STATUS_TAKEN && status != DoseLog.STATUS_SKIPPED) continue
                val pillId = item.optLong("pillId", 0L)
                val rawSlot = item.optString("slotKey", "")
                val slotKey = if (rawSlot.isNotBlank()) {
                    rawSlot
                } else {
                    // Backups created before multi-time support have no slotKey.
                    val pill = pillsById[pillId]
                    when {
                        pill == null -> com.example.pillreminder.util.ScheduleUtils.slotKey(8, 0)
                        pill.asNeeded -> com.example.pillreminder.util.ScheduleUtils.SLOT_AS_NEEDED
                        else -> com.example.pillreminder.util.ScheduleUtils.slotKey(
                            com.example.pillreminder.util.ScheduleUtils.timesFor(pill).first()
                        )
                    }
                }
                add(
                    DoseLog(
                        id = item.optLong("id", 0L),
                        pillId = pillId,
                        pillName = item.optString("pillName"),
                        dosage = item.optString("dosage"),
                        dateKey = item.optString("dateKey"),
                        scheduledAt = item.optLong("scheduledAt", 0L),
                        loggedAt = item.optLong("loggedAt", 0L),
                        status = status,
                        stockAdjusted = item.optBoolean("stockAdjusted", false),
                        slotKey = slotKey
                    )
                )
            }
        }
        return BackupPayload(pills, logs, json.optLong("exportedAt", 0L))
    }
}
