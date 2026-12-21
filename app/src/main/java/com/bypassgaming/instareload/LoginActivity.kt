package com.bypassgaming.instareload

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import coil.load
import coil.transform.CircleCropTransformation
import com.bypassgaming.instareload.databinding.ActivityLoginBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class LoginActivity : AppCompatActivity() {

    companion object {
        private const val PASSWORD = "RAJA@2026"
        private const val CHANNEL_URL = "https://www.youtube.com/@BypassGaming.G"
        private const val PREFS = "profile"
        private const val KEY_IMAGE = "og_image"
        private const val MAX_CHARS = 400_000

        // \x22 is a double quote; keeps the raw strings free of trailing-quote edge cases.
        private val OG_PROPERTY_FIRST =
            Regex("""<meta\s+property=\x22og:image\x22\s+content=\x22([^\x22]+)\x22""", RegexOption.IGNORE_CASE)
        private val OG_CONTENT_FIRST =
            Regex("""<meta\s+content=\x22([^\x22]+)\x22\s+property=\x22og:image\x22""", RegexOption.IGNORE_CASE)
    }

    private lateinit var b: ActivityLoginBinding
    private var passwordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnEye.setOnClickListener { togglePassword() }
        b.btnUnlock.setOnClickListener { tryUnlock() }
        b.btnGetPassword.setOnClickListener { openYoutube() }
        b.etPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                tryUnlock()
                true
            } else {
                false
            }
        }

        loadProfilePhoto()
    }

    private fun togglePassword() {
        passwordVisible = !passwordVisible
        b.etPassword.transformationMethod =
            if (passwordVisible) HideReturnsTransformationMethod.getInstance()
            else PasswordTransformationMethod.getInstance()
        b.etPassword.setSelection(b.etPassword.text?.length ?: 0)
        b.btnEye.setImageResource(if (passwordVisible) R.drawable.ic_eye_off else R.drawable.ic_eye)
    }

    private fun tryUnlock() {
        val entered = b.etPassword.text?.toString()?.trim().orEmpty()
        if (entered == PASSWORD) {
            b.tvError.visibility = android.view.View.GONE
            Session.unlocked = true
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        } else {
            b.tvError.text = getString(R.string.wrong_password)
            b.tvError.visibility = android.view.View.VISIBLE
            Toast.makeText(this, R.string.wrong_password, Toast.LENGTH_LONG).show()
        }
    }

    private fun openYoutube() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CHANNEL_URL)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- Dynamic YouTube profile photo -----------------------------------------------------------

    private fun loadProfilePhoto() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        // Show the last known photo immediately (works offline thanks to Coil's disk cache).
        prefs.getString(KEY_IMAGE, null)?.let { showPhoto(it) }

        lifecycleScope.launch {
            val fresh = withContext(Dispatchers.IO) { fetchOgImage() }
            if (fresh != null) {
                prefs.edit().putString(KEY_IMAGE, fresh).apply()
                showPhoto(fresh)
            }
        }
    }

    private fun showPhoto(url: String) {
        b.ivProfile.load(url) {
            crossfade(true)
            placeholder(R.drawable.ic_person)
            error(R.drawable.ic_person)
            transformations(CircleCropTransformation())
        }
    }

    /** Reads the channel page HTML and returns the og:image URL, or null when offline/not found. */
    private fun fetchOgImage(): String? {
        return try {
            val conn = (URL(CHANNEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 11; RMX3231) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            }
            try {
                val html = StringBuilder()
                conn.inputStream.bufferedReader().use { reader ->
                    val buf = CharArray(8192)
                    while (html.length < MAX_CHARS) {
                        val n = reader.read(buf)
                        if (n < 0) break
                        html.append(buf, 0, n)
                        if (html.contains("</head>")) break   // og:image lives in <head>
                    }
                }
                val text = html.toString()
                val match = OG_PROPERTY_FIRST.find(text) ?: OG_CONTENT_FIRST.find(text)
                match?.groupValues?.get(1)?.replace("&amp;", "&")
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }
}
