package com.santosthakur.encryptedchat

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import javax.crypto.AEADBadTagException

/**
 * Encrypted Android Chat prototype.
 *
 * Flow: the user types a message -> it is encrypted on-device with
 * AES-256-GCM (key in the Android Keystore, see [CryptoManager]) -> the
 * Base64 ciphertext is what would be sent to a server / peer -> on
 * receipt it is decrypted locally and shown in the history.
 *
 * For this prototype the "transport" is a local loopback: the ciphertext
 * is stored in SharedPreferences as the message history and immediately
 * decrypted back, demonstrating the full encrypt -> send/store ->
 * receive -> decrypt cycle on one device. [sendCiphertext] is the single
 * seam where a real socket/HTTP transport would be plugged in (the
 * companion Python Encrypted Chat App shows the server side).
 *
 * History is persisted as ciphertext only, so reading the app's storage
 * does not reveal message content.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var messageList: RecyclerView
    private lateinit var input: EditText

    private val prefs by lazy {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        messageList = findViewById(R.id.messageList)
        input = findViewById(R.id.messageInput)
        val sendButton: Button = findViewById(R.id.sendButton)

        adapter = ChatAdapter(mutableListOf())
        messageList.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        messageList.adapter = adapter

        loadHistory()

        sendButton.setOnClickListener { onSendClicked() }
    }

    private fun onSendClicked() {
        val plaintext = input.text.toString().trim()
        if (plaintext.isEmpty()) {
            Toast.makeText(this, R.string.empty_message, Toast.LENGTH_SHORT).show()
            return
        }
        input.text.clear()

        try {
            // 1. Encrypt on the client before anything leaves the device.
            val ciphertext = CryptoManager.encrypt(plaintext)

            // 2. "Send" the ciphertext (loopback in this prototype) and
            //    persist it as history -- ciphertext only, never plaintext.
            sendCiphertext(ciphertext)
            appendToHistory(ciphertext)

            // 3. Show the outgoing message, then simulate receiving the
            //    same ciphertext back and decrypting it locally.
            showMessage(ChatMessage(plaintext, isOutgoing = true))
            val receivedPlaintext = CryptoManager.decrypt(ciphertext)
            showMessage(ChatMessage(receivedPlaintext, isOutgoing = false))
        } catch (e: AEADBadTagException) {
            showError(getString(R.string.error_tampered))
        } catch (e: Exception) {
            showError(getString(R.string.error_crypto, e.message ?: "unknown"))
        }
    }

    /**
     * Transport seam. In this prototype the ciphertext loops back
     * locally; replace with a socket/HTTP send to talk to a real server.
     * Only ciphertext ever passes through here.
     */
    private fun sendCiphertext(ciphertextBase64: String) {
        // Intentionally no plaintext handling. See README for how to wire
        // this to the Python chat server over a TCP socket.
    }

    private fun showMessage(message: ChatMessage) {
        adapter.addMessage(message)
        messageList.scrollToPosition(adapter.itemCount - 1)
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    // -- Encrypted history persistence ------------------------------------

    private fun appendToHistory(ciphertextBase64: String) {
        val existing = prefs.getString(KEY_HISTORY, "").orEmpty()
        val updated = if (existing.isEmpty()) ciphertextBase64
        else existing + "\n" + ciphertextBase64
        prefs.edit().putString(KEY_HISTORY, updated).apply()
    }

    private fun loadHistory() {
        val stored = prefs.getString(KEY_HISTORY, "").orEmpty()
        if (stored.isEmpty()) return
        for (line in stored.split("\n")) {
            try {
                val plaintext = CryptoManager.decrypt(line)
                adapter.addMessage(ChatMessage(plaintext, isOutgoing = true))
            } catch (e: Exception) {
                // Corrupted entry or key was invalidated (e.g. lock screen
                // reset): skip it rather than crashing the whole history.
                adapter.addMessage(
                    ChatMessage(getString(R.string.error_unreadable_history), isOutgoing = false)
                )
            }
        }
        messageList.scrollToPosition(adapter.itemCount - 1)
    }

    companion object {
        private const val PREFS_NAME = "encrypted_chat"
        private const val KEY_HISTORY = "history_ciphertext"
    }
}
