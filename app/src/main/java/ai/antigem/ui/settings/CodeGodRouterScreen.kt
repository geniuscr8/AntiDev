package ai.antigem.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L

private const val CODEGOD_ROUTER_BASE_URL = "http://127.0.0.1:4000/v1"
private const val CODEGOD_GUI_URL = "http://127.0.0.1:4001"

/**
 * Settings → CodeGod Router: endpoints and shortcuts for the local CodeGod Router
 * (see codegod-router/ in the repo and scripts/install-codegod-router-gui.sh).
 * Everything stays on loopback; this page only opens/copies URLs.
 */
@Composable
internal fun CodeGodRouterScreen(cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = L.router.s001,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = L.router.s002,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Router API:  $CODEGOD_ROUTER_BASE_URL",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Control GUI: $CODEGOD_GUI_URL",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CODEGOD_GUI_URL)))
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    L.router.s003,
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(L.router.s004) }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(L.router.s005, CODEGOD_ROUTER_BASE_URL))
                            Toast.makeText(context, L.router.s006, Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(L.router.s007) }
                }
            }
        }

        RouterCard(
            L.router.s008,
            listOf(
                L.router.s009,
                L.router.s010,
                L.router.s011
            ),
            cardBg, cardBorder
        )

        RouterCard(
            L.router.s012,
            listOf(
                "Add a custom OpenAI-compatible provider (Settings → OpenCode/Codex/Claude providers) with base URL $CODEGOD_ROUTER_BASE_URL.",
                L.router.s013,
                L.router.s014
            ),
            cardBg, cardBorder
        )

        RouterCard(
            L.router.s015,
            listOf(
                L.router.s016,
                L.router.s017,
                L.router.s018
            ),
            cardBg, cardBorder
        )
    }
}

@Composable
private fun RouterCard(heading: String, bullets: List<String>, cardBg: Color, cardBorder: BorderStroke) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = heading,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            bullets.forEachIndexed { i, bullet ->
                if (i > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                }
                Text(
                    text = "•  $bullet",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
