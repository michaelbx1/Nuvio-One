package com.nuvio.tv.youtube

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator

@Composable
internal fun OneTubeSignInPanel(account: YouTubeAccountState, onCancel: () -> Unit, actionModifier: Modifier = Modifier) {
    val context = LocalContext.current
    val link = account.activateLink
    val qr = remember(link) { link?.let { QrCodeGenerator.generate(it, 512).asImageBitmap() } }
    val mobile = BuildConfig.NUVIO_DEVICE_EDITION == "mobile"
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val stacked = maxWidth < 560.dp
        val image: @Composable () -> Unit = {
            if (qr != null) {
                Image(qr, stringResource(R.string.onetube_qr_sign_in),
                    modifier = Modifier.size(if (stacked) minOf(maxWidth, 208.dp) else 240.dp),
                    filterQuality = FilterQuality.None)
            } else if (account.requestingCode) {
                CircularProgressIndicator()
            }
        }
        val details: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.onetube_sign_in_title), color = Color.White, fontSize = 20.sp)
                if (account.code != null) {
                    Text(stringResource(R.string.onetube_scan_code_hint, account.url), color = Color.LightGray,
                        textAlign = TextAlign.Center)
                    Text(account.code, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    if (mobile && link != null) {
                        Button(onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, R.string.auth_qr_no_browser, Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.auth_qr_open_browser)) }
                    }
                    Text(stringResource(R.string.onetube_waiting_approval), color = Color.LightGray)
                } else {
                    Text(stringResource(R.string.auth_qr_generating), color = Color.LightGray)
                }
                TextButton(onClick = onCancel, modifier = actionModifier) { Text(stringResource(R.string.action_cancel)) }
            }
        }
        if (stacked) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                image()
                details()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                image()
                Column(Modifier.weight(1f)) { details() }
            }
        }
    }
}
