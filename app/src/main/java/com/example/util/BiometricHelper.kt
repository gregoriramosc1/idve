package com.example.util

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.example.data.firebase.findActivity
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object BiometricHelper {

    private const val PBKDF2_PREFIX = "pbkdf2$"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256

    fun isBiometricAvailable(context: Context): Boolean {
        return try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    val mgr = context.getSystemService(BiometricManager::class.java) ?: return false
                    val strongRes = mgr.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    if (strongRes == BiometricManager.BIOMETRIC_SUCCESS) return true
                    val weakRes = mgr.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    weakRes == BiometricManager.BIOMETRIC_SUCCESS
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    val mgr = context.getSystemService(BiometricManager::class.java) ?: return false
                    mgr.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> true
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun preferredAuthenticatorsApi30(context: Context): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        val mgr = context.getSystemService(BiometricManager::class.java)
            ?: return BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val strongRes = mgr.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        return if (strongRes == BiometricManager.BIOMETRIC_SUCCESS) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }

    fun authenticate(
        context: Context,
        title: String,
        subtitle: String,
        cancelLabel: String,
        onSuccess: () -> Unit,
        onFallbackPin: () -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = context.findActivity()
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P || !isBiometricAvailable(context)) {
            onFallbackPin()
            return
        }

        try {
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(preferredAuthenticatorsApi30(context))
            } else {
                builder.setNegativeButton(
                    cancelLabel,
                    ContextCompat.getMainExecutor(activity)
                ) { _, _ -> onFallbackPin() }
            }

            val prompt = builder.build()
            val cancellationSignal = CancellationSignal()
            prompt.authenticate(
                cancellationSignal,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE
                        ) {
                            onFallbackPin()
                        } else if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onError(errString?.toString() ?: "Error de autenticación biométrica")
                        }
                    }

                    override fun onAuthenticationFailed() {
                        // System prompt handles retries; keep user inside prompt
                    }
                }
            )
        } catch (_: Exception) {
            onFallbackPin()
        }
    }

    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Strong password-based key derivation for backup PINs (PBKDF2-HMAC-SHA256, 120,000 rounds).
     * Versioned prefix allows seamless upgrade from legacy single-pass SHA-256 hashes.
     */
    fun hashPin(pin: String, salt: String): String {
        return hashPinPbkdf2(pin, salt, PBKDF2_ITERATIONS)
    }

    private fun hashPinPbkdf2(pin: String, salt: String, iterations: Int): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt.toByteArray(Charsets.UTF_8), iterations, PBKDF2_KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = factory.generateSecret(spec).encoded
        spec.clearPassword()
        val hex = derived.joinToString("") { "%02x".format(it) }
        return "$PBKDF2_PREFIX$iterations$$hex"
    }

    private fun hashPinLegacySha256(pin: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest("$salt:$pin:idgital".toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    fun needsPinRehash(expectedHash: String?): Boolean =
        !expectedHash.isNullOrBlank() && !expectedHash.startsWith(PBKDF2_PREFIX)

    fun verifyPin(pin: String, salt: String?, expectedHash: String?): Boolean {
        if (salt.isNullOrBlank() || expectedHash.isNullOrBlank()) return false
        val actual = if (expectedHash.startsWith(PBKDF2_PREFIX)) {
            val parts = expectedHash.split('$')
            val iterations = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(10_000, 500_000)
                ?: PBKDF2_ITERATIONS
            hashPinPbkdf2(pin, salt, iterations)
        } else {
            // Backward compatibility for legacy SHA-256 hashes created before v1.0.3
            hashPinLegacySha256(pin, salt)
        }
        return MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expectedHash.toByteArray(Charsets.UTF_8))
    }
}

/**
 * Persistent brute-force throttle for local backup PIN entry (5 failures -> 30s lockout,
 * escalating up to 5 minutes on repeated lockouts).
 */
object PinAttemptGuard {
    private const val PREFS_NAME = "idve_lock_prefs"
    private const val KEY_FAILS = "pin_fail_count"
    private const val KEY_LOCKED_UNTIL = "pin_locked_until"
    private const val MAX_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MS = 30_000L
    private const val MAX_LOCKOUT_MS = 300_000L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun remainingLockoutSeconds(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        val raw = prefs(context).getString(KEY_LOCKED_UNTIL, null)
        val lockedUntil = runCatching { VaultCrypto.decryptString(raw)?.toLongOrNull() }.getOrNull() ?: 0L
        val diff = lockedUntil - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L).toInt() else 0
    }

    fun recordFailure(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        val p = prefs(context)
        val currentFails = runCatching {
            VaultCrypto.decryptString(p.getString(KEY_FAILS, null))?.toIntOrNull()
        }.getOrNull() ?: 0
        val nextFails = currentFails + 1
        val lockedUntil = if (nextFails >= MAX_ATTEMPTS) {
            val exponent = (nextFails - MAX_ATTEMPTS).coerceAtMost(4)
            val duration = (BASE_LOCKOUT_MS shl exponent).coerceAtMost(MAX_LOCKOUT_MS)
            nowMs + duration
        } else {
            0L
        }
        p.edit()
            .putString(KEY_FAILS, runCatching { VaultCrypto.encryptString(nextFails.toString()) }.getOrDefault(nextFails.toString()))
            .putString(KEY_LOCKED_UNTIL, runCatching { VaultCrypto.encryptString(lockedUntil.toString()) }.getOrDefault(lockedUntil.toString()))
            .apply()
        return if (lockedUntil > nowMs) ((lockedUntil - nowMs + 999L) / 1000L).toInt() else 0
    }

    fun reset(context: Context) {
        prefs(context).edit()
            .remove(KEY_FAILS)
            .remove(KEY_LOCKED_UNTIL)
            .apply()
    }
}
