package com.dolphindash.game

import android.annotation.SuppressLint
import android.Manifest
import android.content.pm.PackageManager
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.RelativeLayout
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

class PortalActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PORTAL_LINK = "extra_portal_link"
        private const val FILE_GATEWAY_CODE = 4829
        private const val DOWNLOAD_PERMISSION_CODE = 4830
    }

    private lateinit var portalPane: WebView
    private lateinit var loadProgress: ProgressBar
    private var uploadSink: ValueCallback<Array<Uri>>? = null
    private var awaitingFirstPaint = true
    private data class PendingDownload(val href: String, val agent: String, val disposition: String, val mime: String)
    private var pendingDownload: PendingDownload? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR

        val targetHref = intent.getStringExtra(EXTRA_PORTAL_LINK) ?: run {
            finish()
            return
        }

        assembleHostSurface()
        wireWebEngine()
        beginNavigation(targetHref)
        bindBackStack()
    }

    private fun assembleHostSurface() {
        val surface = RelativeLayout(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.portal_activity_background))
        }
        portalPane = WebView(this).apply {
            id = View.generateViewId()
            setBackgroundColor(ContextCompat.getColor(context, R.color.portal_surface_bg))
        }
        loadProgress = ProgressBar(this).apply {
            indeterminateTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.portal_loader_color)
            )
        }
        surface.addView(portalPane, RelativeLayout.LayoutParams(-1, -1))
        surface.addView(loadProgress, RelativeLayout.LayoutParams(-2, -2).apply {
            addRule(RelativeLayout.CENTER_IN_PARENT)
        })
        setContentView(surface)
        applyImmersiveChrome()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun wireWebEngine() {
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(portalPane, true)
        }

        portalPane.apply {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        portalPane.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = false
            useWideViewPort = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            allowFileAccess = true
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            javaScriptCanOpenWindowsAutomatically = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = false
            loadsImagesAutomatically = true
            blockNetworkImage = false
            setSupportMultipleWindows(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = false
            }
            userAgentString = userAgentString.replace("; wv", "").replace("Version/4.0", "")
        }

        portalPane.setDownloadListener { href, agent, disposition, mime, _ ->
            requestDownload(href, agent, disposition, mime)
        }

        portalPane.webViewClient = buildClientBridge()
        portalPane.webChromeClient = buildChromeFacade()
    }

    private fun buildClientBridge(): WebViewClient {
        return object : WebViewClient() {
            override fun onPageStarted(view: WebView?, address: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, address, favicon)
                if (awaitingFirstPaint) {
                    loadProgress.visibility = View.VISIBLE
                }
            }

            override fun onPageFinished(view: WebView?, address: String?) {
                super.onPageFinished(view, address)
                if (awaitingFirstPaint) {
                    awaitingFirstPaint = false
                    loadProgress.visibility = View.GONE
                }
                CookieManager.getInstance().flush()
            }

            override fun doUpdateVisitedHistory(view: WebView?, address: String?, isReload: Boolean) {
                CookieManager.getInstance().flush()
                super.doUpdateVisitedHistory(view, address, isReload)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme ?: return false

                if (scheme in listOf("http", "https")) {
                    return false
                }

                return try {
                    val outbound = if (scheme == "intent") {
                        Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    } else {
                        Intent(Intent.ACTION_VIEW, uri)
                    }

                    openExternalTarget(view?.context ?: return true, outbound)
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!isFinishing && !isDestroyed) {
                    recreate()
                }
                return true
            }
        }
    }

    private fun buildChromeFacade(): WebChromeClient {
        return object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                uploadSink?.onReceiveValue(null)
                uploadSink = callback

                val acceptTypes = params?.acceptTypes ?: arrayOf("*/*")
                val mimeType = acceptTypes.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "*/*"

                val picker = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = mimeType
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }

                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(picker, FILE_GATEWAY_CODE)
                    true
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this@PortalActivity, "File manager not found", Toast.LENGTH_SHORT).show()
                    callback?.onReceiveValue(null)
                    uploadSink = null
                    false
                }
            }
        }
    }

    private fun beginNavigation(href: String) {
        portalPane.loadUrl(href)
    }

    private fun bindBackStack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (portalPane.canGoBack()) {
                    portalPane.goBack()
                }
            }
        })
    }

    private fun requestDownload(href: String, agent: String, disposition: String, mime: String) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = PendingDownload(href, agent, disposition, mime)
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), DOWNLOAD_PERMISSION_CODE)
            return
        }
        enqueueDownload(href, agent, disposition, mime)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == DOWNLOAD_PERMISSION_CODE) {
            val pending = pendingDownload
            pendingDownload = null
            if (pending != null && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                enqueueDownload(pending.href, pending.agent, pending.disposition, pending.mime)
            } else {
                Toast.makeText(this, "Storage permission is needed to save this file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun enqueueDownload(
        downloadHref: String,
        agent: String,
        disposition: String,
        mimeType: String
    ) {
        try {
            val request = DownloadManager.Request(Uri.parse(downloadHref))
            request.setMimeType(mimeType)

            val cookies = CookieManager.getInstance().getCookie(downloadHref)
            if (!cookies.isNullOrEmpty()) {
                request.addRequestHeader("Cookie", cookies)
            }
            request.addRequestHeader("User-Agent", agent)

            val fileName = URLUtil.guessFileName(downloadHref, disposition, mimeType)
            request.setTitle(fileName)
            request.setDescription("Downloading file...")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

            val downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadManager.enqueue(request)

            Toast.makeText(this, "Download started: $fileName", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                android.util.Log.e("OlimpPortal", "Download request failed", error)
            }
            Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openExternalTarget(context: Context, intent: Intent): Boolean {
        return try {
            if (context !is ComponentActivity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveChrome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == FILE_GATEWAY_CODE) {
            absorbPickerResult(resultCode, data)
        }
    }

    private fun absorbPickerResult(resultCode: Int, data: Intent?) {
        if (resultCode == RESULT_OK) {
            val uris = mutableListOf<Uri>()

            data?.data?.let { uri -> uris.add(uri) }

            data?.clipData?.let { clipData ->
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { uri -> uris.add(uri) }
                }
            }

            uploadSink?.onReceiveValue(uris.toTypedArray())
        } else {
            uploadSink?.onReceiveValue(null)
        }

        uploadSink = null
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

}
