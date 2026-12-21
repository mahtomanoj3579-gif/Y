package com.bypassgaming.instareload

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bypassgaming.instareload.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private val prefs by lazy { getSharedPreferences("main", MODE_PRIVATE) }
    private var pendingStart: Pair<String, Int>? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) Toast.makeText(this, R.string.notif_denied, Toast.LENGTH_LONG).show()
            pendingStart?.let { (url, delay) -> launchService(url, delay) }
            pendingStart = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Opened without passing the password screen (e.g. process restarted)? Go back to login.
        if (!Session.unlocked) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.etTargetUrl.setText(prefs.getString("url", ""))
        b.etDelaySeconds.setText(prefs.getInt("delay", AutoReloadService.DEFAULT_DELAY).toString())

        b.btnPaste.setOnClickListener { pasteFromClipboard() }
        b.btnStartAuto.setOnClickListener { onStartClicked() }
        b.btnStopAuto.setOnClickListener {
            stopService(Intent(this, AutoReloadService::class.java))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val wv = WebViewHolder.peek()
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ReloadState.status.collect { render(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::b.isInitialized) WebViewHolder.attach(b.webContainer)
    }

    override fun onStop() {
        super.onStop()
        if (::b.isInitialized) {
            WebViewHolder.detach()
            CookieManager.getInstance().flush()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // If nothing is reloading in the background, free the WebView's memory.
        if (!ReloadState.status.value.running) WebViewHolder.destroy()
    }

    // ---- Actions ------------------------------------------------------------------------------

    private fun pasteFromClipboard() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
            ?.trim()
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show()
        } else {
            b.etTargetUrl.setText(text)
            b.etTargetUrl.setSelection(text.length)
        }
    }

    private fun onStartClicked() {
        // STRICT Instagram-only validation: nothing is loaded or started otherwise.
        val url = UrlValidator.normalizeInstagram(b.etTargetUrl.text.toString())
        if (url == null) {
            b.etTargetUrl.error = getString(R.string.only_instagram)
            Toast.makeText(this, R.string.only_instagram, Toast.LENGTH_LONG).show()
            return
        }

        val delayText = b.etDelaySeconds.text.toString().trim()
        val delay = if (delayText.isEmpty()) AutoReloadService.DEFAULT_DELAY else delayText.toIntOrNull()
        if (delay == null || delay !in AutoReloadService.MIN_DELAY..AutoReloadService.MAX_DELAY) {
            b.etDelaySeconds.error = getString(
                R.string.bad_delay, AutoReloadService.MIN_DELAY, AutoReloadService.MAX_DELAY
            )
            return
        }

        b.etTargetUrl.setText(url)
        b.etDelaySeconds.setText(delay.toString())
        prefs.edit().putString("url", url).putInt("delay", delay).apply()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStart = url to delay
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchService(url, delay)
        }
    }

    private fun launchService(url: String, delay: Int) {
        val intent = Intent(this, AutoReloadService::class.java)
            .putExtra(AutoReloadService.EXTRA_URL, url)
            .putExtra(AutoReloadService.EXTRA_DELAY, delay)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun render(s: ReloadStatus) {
        b.btnStartAuto.isEnabled = !s.running
        b.btnStopAuto.isEnabled = s.running
        b.btnStartAuto.alpha = if (s.running) 0.4f else 1f
        b.btnStopAuto.alpha = if (s.running) 1f else 0.4f
        b.tvStatus.text = when {
            s.running -> getString(R.string.status_running, s.count, s.secondsLeft)
            s.count > 0 -> getString(R.string.status_stopped, s.count)
            else -> getString(R.string.status_idle)
        }
    }
}
