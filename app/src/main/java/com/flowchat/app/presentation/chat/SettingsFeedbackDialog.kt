package com.flowchat.app.presentation.chat

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flowchat.app.R

internal enum class FeedbackEmail(
    @StringRes val label: Int,
    val address: String,
    val packageName: String
) {
    Gmail(R.string.settings_feedback_gmail, "annyw333@gmail.com", "com.google.android.gm"),
    QqMail(R.string.settings_feedback_qq, "3257660870@qq.com", "com.tencent.androidqqmail")
}

internal fun launchFeedbackEmail(context: Context, email: FeedbackEmail): Boolean {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${email.address}")).setPackage(email.packageName)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

@Composable
internal fun SettingsFeedbackDialog(onDismiss: () -> Unit, openEmail: (FeedbackEmail) -> Boolean) {
    val clipboard = LocalClipboardManager.current
    var fallback by rememberSaveable { mutableStateOf<FeedbackEmail?>(null) }
    var copied by rememberSaveable { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().height(maxHeight.coerceAtMost(560.dp))
                    .testTag("settings_feedback_dialog"),
                shape = RoundedCornerShape(26.dp),
                color = FeedbackSky,
                contentColor = FeedbackInk,
                border = BorderStroke(1.dp, Color.White.copy(alpha = .78f)),
                shadowElevation = 18.dp
            ) {
                Box {
                    FeedbackMeadow(Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        0f to Color(0xA6F5FAF6), .26f to Color(0x4DF6FBF4), .53f to Color.Transparent
                    )))
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.settings_feedback), style = MaterialTheme.typography.headlineMedium)
                            Surface(shape = CircleShape, color = Color(0xBFFAFFFA),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = .7f))) {
                                Box(Modifier.size(44.dp).clickable(role = Role.Button, onClick = onDismiss),
                                    contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Close, stringResource(R.string.close), Modifier.size(20.dp))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeedbackEmail.entries.forEach { email ->
                                FeedbackChoice(email, fallback == email, Modifier.weight(1f)) {
                                    if (openEmail(email)) onDismiss()
                                    else {
                                        fallback = email
                                        copied = false
                                    }
                                }
                            }
                        }
                        fallback?.let { email ->
                            FeedbackAddress(email, copied) {
                                clipboard.setText(AnnotatedString(email.address))
                                copied = true
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackChoice(email: FeedbackEmail, expanded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(17.dp),
        color = if (expanded) Color(0xFFEEF6EB) else Color(0xF5FCFDF4),
        border = BorderStroke(1.dp, if (expanded) Color(0xFF5E8E76) else Color.White)
    ) {
        Column(Modifier.fillMaxWidth().heightIn(min = 90.dp).semantics { selected = expanded }
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 5.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            val gmail = email == FeedbackEmail.Gmail
            Box(Modifier.size(34.dp).background(if (gmail) Color(0xFFFFF2ED) else Color(0xFFFFF2D6), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center) {
                if (gmail) FeedbackGmailIcon()
                else Icon(Icons.Outlined.Email, contentDescription = null, Modifier.size(21.dp), tint = Color(0xFF8D5E1D))
            }
            Text(stringResource(email.label), style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FeedbackGmailIcon() {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.width / 24f
        val width = 2.6f * unit
        fun point(x: Int, y: Int) = Offset(x * unit, y * unit)

        drawLine(Color(0xFF4285F4), point(4, 18), point(4, 8), width, StrokeCap.Round)
        drawLine(Color(0xFF34A853), point(20, 18), point(20, 8), width, StrokeCap.Round)
        drawPath(Path().apply {
            moveTo(4 * unit, 7 * unit)
            lineTo(12 * unit, 13 * unit)
            lineTo(20 * unit, 7 * unit)
        }, Color(0xFFEA4335), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(Color(0xFFFBBC05), point(20, 7), point(20, 11), width, StrokeCap.Round)
    }
}

@Composable
private fun FeedbackAddress(email: FeedbackEmail, copied: Boolean, onCopy: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(15.dp),
        color = Color(0xFFFFFDF6),
        border = BorderStroke(1.dp, Color.White),
        shadowElevation = 3.dp
    ) {
        Column(Modifier.padding(start = 15.dp, end = 11.dp, bottom = 13.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_feedback_email_address), Modifier.weight(1f),
                    color = Color(0xFF3D5A50), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = onCopy, contentPadding = PaddingValues(horizontal = 5.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = FeedbackInk)) {
                    Text(stringResource(if (copied) R.string.copied_message else R.string.settings_feedback_copy_address))
                }
            }
            Text(email.address, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FeedbackMeadow(modifier: Modifier) {
    AndroidView(factory = ::createFeedbackMeadow, modifier = modifier, onRelease = { view ->
        if (view is WebView) {
            view.stopLoading()
            view.destroy()
        }
    })
}

@SuppressLint("SetJavaScriptEnabled")
private fun createFeedbackMeadow(context: Context): View {
    val webView = try { WebView(context) } catch (_: RuntimeException) { return View(context) }
    return webView.apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isFocusable = false
        setBackgroundColor(android.graphics.Color.rgb(202, 225, 244))
        settings.apply {
            // The bundle draws its SVG scene locally from app-owned HTML.
            javaScriptEnabled = true
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        val meadow = resources.openRawResource(R.raw.feedback_meadow).bufferedReader(Charsets.UTF_8).use { it.readText() }
        loadDataWithBaseURL(null, meadow, "text/html", "UTF-8", null)
    }
}

private val FeedbackSky = Color(0xFFCAE1F4)
private val FeedbackInk = Color(0xFF20483A)
