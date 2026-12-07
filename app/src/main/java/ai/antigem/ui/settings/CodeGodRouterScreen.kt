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
                    text = "CodeGod Router",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Local AI gateway on this phone: the router API serves models to AntiDev, and the control GUI manages providers and health.",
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
                                    "No browser found — is the GUI running? Start it with: codegod-gui",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Open GUI") }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("CodeGod Router API", CODEGOD_ROUTER_BASE_URL))
                            Toast.makeText(context, "Router base URL copied", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Copy router URL") }
                }
            }
        }

        RouterCard(
            "Install the GUI",
            listOf(
                "Requires an existing CODEGOD V3 router install (~/.codegod-router with router.mjs and .env).",
                "Run scripts/install-codegod-router-gui.sh in the AntiDev repo — it installs codegod-router/gui.mjs, backs up the old GUI, and starts it.",
                "Then launch it any time with: codegod-gui"
            ),
            cardBg, cardBorder
        )

        RouterCard(
            "Use the router from AntiDev",
            listOf(
                "Add a custom OpenAI-compatible provider (Settings → OpenCode/Codex/Claude providers) with base URL $CODEGOD_ROUTER_BASE_URL.",
                "Use LOCAL_API_KEY from ~/.codegod-router/.env as the API key.",
                "Models come from the router's /v1/models endpoint; health and usage show in the control GUI."
            ),
            cardBg, cardBorder
        )

        RouterCard(
            "Security",
            listOf(
                "Both the router and the GUI bind to 127.0.0.1 only — they are never reachable from the network.",
                "The GUI management API requires LOCAL_API_KEY; stored provider credentials live in gui-config.json (0600) and only a key hint is ever displayed.",
                "Custom providers registered in the GUI are vault records — they join the production routing pool only when the router engine is integrated with them."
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
