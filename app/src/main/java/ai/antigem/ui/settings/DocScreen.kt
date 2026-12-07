package ai.antigem.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.BuildConfig
import ai.antigem.i18n.L

private data class DocEntry(val heading: String, val bullets: List<String>)

private data class DocTab(val title: String, val entries: List<DocEntry>)

/**
 * Settings → Doc: the in-app guide. Everything here is static text (plus a few shortcuts into the
 * relevant settings pages), so the page never needs the network or the linux environment.
 */
@Composable
internal fun DocScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
    onNavigate: (SettingsSection) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = remember { docTabs() }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = tab,
            edgePadding = 8.dp,
            containerColor = Color.Transparent
        ) {
            tabs.forEachIndexed { i, t ->
                Tab(
                    selected = tab == i,
                    onClick = { tab = i },
                    text = { Text(t.title, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = L.doc.s001) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = cardBorder
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = L.doc.s002,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "AntiDev v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) — how to use the app, what every feature does, and how to debug problems.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = L.doc.s003,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(tabs[tab].entries, key = { it.heading }) { entry ->
                DocCard(entry, cardBg, cardBorder)
            }

            if (tabs[tab].title == L.doc.s077) {
                item(key = L.doc.s005) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = cardBorder
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = L.doc.s006,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row {
                                TextButton(onClick = { onNavigate(SettingsSection.TROUBLESHOOT) }) { Text(L.doc.s007) }
                                TextButton(onClick = { onNavigate(SettingsSection.DIAGNOSTICS) }) { Text(L.doc.s008) }
                            }
                            Row {
                                TextButton(onClick = { onNavigate(SettingsSection.ABOUT) }) { Text(L.doc.s009) }
                                TextButton(onClick = { onNavigate(SettingsSection.DATA_PROTECTION) }) { Text(L.doc.s010) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocCard(entry: DocEntry, cardBg: Color, cardBorder: BorderStroke) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = entry.heading,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            entry.bullets.forEachIndexed { i, bullet ->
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

private fun docTabs(): List<DocTab> = listOf(
    DocTab(
        L.doc.s011,
        listOf(
            DocEntry(
                L.doc.s012,
                listOf(
                    L.doc.s013,
                    L.doc.s014,
                    L.doc.s015
                )
            ),
            DocEntry(
                L.doc.s016,
                listOf(
                    L.doc.s017,
                    L.doc.s018,
                    L.doc.s019,
                    L.doc.s020,
                    L.doc.s021
                )
            ),
            DocEntry(
                L.doc.s022,
                listOf(
                    L.doc.s023,
                    L.doc.s024,
                    L.doc.s025
                )
            )
        )
    ),
    DocTab(
        L.doc.s026,
        listOf(
            DocEntry(
                L.doc.s027,
                listOf(
                    L.doc.s028,
                    L.doc.s029,
                    L.doc.s030,
                    L.doc.s031
                )
            ),
            DocEntry(
                L.doc.s032,
                listOf(
                    L.doc.s033,
                    L.doc.s034,
                    L.doc.s035,
                    L.doc.s036,
                    L.doc.s037
                )
            ),
            DocEntry(
                L.doc.s038,
                listOf(
                    L.doc.s039,
                    L.doc.s040,
                    L.doc.s041,
                    L.doc.s042,
                    L.doc.s043
                )
            )
        )
    ),
    DocTab(
        L.doc.s044,
        listOf(
            DocEntry(
                L.doc.s045,
                listOf(
                    L.doc.s046,
                    L.doc.s047,
                    L.doc.s048
                )
            ),
            DocEntry(
                L.doc.s049,
                listOf(
                    L.doc.s050,
                    L.doc.s051,
                    L.doc.s052,
                    L.doc.s053
                )
            ),
            DocEntry(
                L.doc.s054,
                listOf(
                    L.doc.s055,
                    L.doc.s056,
                    L.doc.s057,
                    L.doc.s058
                )
            )
        )
    ),
    DocTab(
        L.doc.s059,
        listOf(
            DocEntry(
                L.doc.s060,
                listOf(
                    L.doc.s061,
                    L.doc.s062,
                    L.doc.s063
                )
            ),
            DocEntry(
                L.doc.s064,
                listOf(
                    L.doc.s065,
                    L.doc.s066,
                    L.doc.s067,
                    L.doc.s068
                )
            ),
            DocEntry(
                L.doc.s069,
                listOf(
                    L.doc.s070,
                    L.doc.s071,
                    L.doc.s072
                )
            ),
            DocEntry(
                L.doc.s073,
                listOf(
                    L.doc.s074,
                    L.doc.s075,
                    L.doc.s076
                )
            )
        )
    ),
    DocTab(
        L.doc.s077,
        listOf(
            DocEntry(
                L.doc.s078,
                listOf(
                    L.doc.s079,
                    L.doc.s080,
                    L.doc.s081
                )
            ),
            DocEntry(
                L.doc.s082,
                listOf(
                    L.doc.s083,
                    L.doc.s084,
                    L.doc.s085,
                    L.doc.s086,
                    L.doc.s087,
                    L.doc.s088
                )
            ),
            DocEntry(
                L.doc.s089,
                listOf(
                    L.doc.s090,
                    L.doc.s091,
                    L.doc.s092
                )
            )
        )
    ),
    DocTab(
        L.doc.s093,
        listOf(
            DocEntry(
                L.doc.s094,
                listOf(
                    L.doc.s095,
                    L.doc.s096,
                    L.doc.s097,
                    L.doc.s098,
                    L.doc.s099
                )
            ),
            DocEntry(
                L.doc.s100,
                listOf(
                    L.doc.s101,
                    L.doc.s102,
                    L.doc.s103
                )
            )
        )
    )
)
