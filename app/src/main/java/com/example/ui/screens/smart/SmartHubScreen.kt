package com.example.ui.screens.smart

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.DragonCard
import com.example.ui.components.DragonSubTopBar
import com.example.ui.navigation.Routes
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat

private data class SmartToolEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val route: String,
    val badge: String? = null,
    val tag: String
)

@Composable
fun SmartHubScreen(
    trashCount: Int,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val ext = LocalDragonColors.current

    val tools = listOf(
        SmartToolEntry(
            title = "ভয়েস হিসাব এন্ট্রি",
            subtitle = "মুখে বললেই বাকি বা জমা খাতায় যুক্ত হবে",
            icon = Icons.Filled.Mic,
            tint = Color(0xFFDB2777),
            route = Routes.VOICE_ENTRY,
            tag = "smart_tool_voice_entry"
        ),
        SmartToolEntry(
            title = "AI রসিদ / মেমো স্ক্যানার",
            subtitle = "ছবি তুলে পণ্য ও হিসাব অটো ক্রয়ে যুক্ত করুন",
            icon = Icons.Filled.DocumentScanner,
            tint = Color(0xFF7C3AED),
            route = Routes.RECEIPT_SCANNER,
            badge = "AI",
            tag = "smart_tool_receipt_scanner"
        ),
        SmartToolEntry(
            title = "ব্যবসার সাপ্তাহিক ও মাসিক রিপোর্ট",
            subtitle = "তুলনামূলক গ্রোথ, সেরা পণ্য ও শেয়ার কার্ড",
            icon = Icons.Filled.Analytics,
            tint = Color(0xFF0D9488),
            route = Routes.BUSINESS_REPORT,
            tag = "smart_tool_business_report"
        ),
        SmartToolEntry(
            title = "৩০ দিনের রিসাইকেল বিন",
            subtitle = "মুছে ফেলা খাতা, পণ্য ও অর্ডার পুনরুদ্ধার",
            icon = Icons.Filled.RestoreFromTrash,
            tint = Color(0xFF64748B),
            route = Routes.RECYCLE_BIN,
            badge = if (trashCount > 0) BengaliFormat.toBengaliDigits(trashCount) else null,
            tag = "smart_tool_recycle_bin"
        )
    )

    Column(modifier = Modifier.fillMaxSize()) {
        DragonSubTopBar(
            title = "স্মার্ট বিজনেস টুলস",
            subtitle = "ভয়েস এন্ট্রি, AI রসিদ, রিপোর্ট ও রিসাইকেল বিন",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            tools.forEach { tool ->
                item(key = tool.route) {
                    DragonCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(tool.tag),
                        onClick = { onNavigate(tool.route) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = tool.tint.copy(alpha = 0.14f),
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.title,
                                        tint = tool.tint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tool.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (!tool.badge.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = tool.tint.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = tool.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = tool.tint,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = ext.mutedText
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}
