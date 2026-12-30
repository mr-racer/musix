package ru.musixai.app.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest

/** The same short, single-use registration challenge as the web client. */
internal suspend fun registrationNonce(token: String, difficulty: Int, expiresIn: Int): String =
    withContext(Dispatchers.Default) {
        require(token.isNotBlank() && difficulty in 0..22 && expiresIn > 0)
        withTimeout(expiresIn.coerceAtMost(30) * 1000L) {
            val sha = MessageDigest.getInstance("SHA-256")
            val prefix = "$token:".encodeToByteArray()
            val block = ByteArray(32)
            val full = difficulty / 8
            for (counter in 0..Int.MAX_VALUE) {
                if (counter % 512 == 0) currentCoroutineContext().ensureActive()
                val nonce = counter.toString()
                sha.update(prefix)
                sha.update(nonce.encodeToByteArray())
                sha.digest(block, 0, block.size)
                if ((0 until full).all { block[it].toInt() == 0 } &&
                    (block[full].toInt() and 255) ushr (8 - difficulty % 8) == 0
                ) return@withTimeout nonce
            }
            error("Registration check expired")
        }
    }
