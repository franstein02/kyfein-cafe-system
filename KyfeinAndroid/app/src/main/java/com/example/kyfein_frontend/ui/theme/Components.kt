package com.example.kyfein_frontend.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kyfein_frontend.data.remote.RtdbClient
import java.text.DecimalFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object KyfeinFormat {
    private val idrFmt = NumberFormat.getNumberInstance(Locale("id", "ID"))
    private val decFmt = DecimalFormat("#,##0.##")
    private val dateDisplayFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("id", "ID"))
    private val dayDateFmt = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale("id", "ID"))
    private val dateTimeFmt = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale("id", "ID"))
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun rupiah(amount: Double): String {
        val sign = if (amount < 0) "-" else ""
        return "${sign}Rp ${idrFmt.format(abs(amount).toLong())}"
    }

    fun compactRupiah(amount: Double): String {
        val sign = if (amount < 0) "-" else ""
        val v = abs(amount)
        return when {
            v >= 1_000_000_000 -> "${sign}${String.format(Locale.US, "%.1fM", v / 1_000_000_000)}"
            v >= 1_000_000 -> "${sign}${String.format(Locale.US, "%.1fjt", v / 1_000_000)}"
            v >= 1_000 -> "${sign}${String.format(Locale.US, "%.0frb", v / 1_000)}"
            else -> "${sign}${v.toLong()}"
        }
    }

    fun angka(value: Double): String = decFmt.format(value)

    fun dateDisplay(isoDate: String?): String {
        val d = RtdbClient.parseLocalDate(isoDate) ?: return isoDate ?: "-"
        return d.format(dateDisplayFmt)
    }

    fun dayDateDisplay(date: LocalDate): String = date.format(dayDateFmt)

    fun dateTimeDisplay(isoDateTime: String?): String {
        val dt = RtdbClient.parseLocalDateTime(isoDateTime) ?: return isoDateTime?.take(16) ?: "-"
        return dt.format(dateTimeFmt)
    }

    fun timeDisplay(isoDateTime: String?): String {
        val dt = RtdbClient.parseLocalDateTime(isoDateTime) ?: return isoDateTime?.drop(11)?.take(5) ?: "-"
        return dt.format(timeFmt)
    }

    fun stokGudang(kemasan: Int, kecil: Double, satuan: String, isiPerKemasan: Double): String {
        return if (isiPerKemasan > 0) {
            val parts = mutableListOf<String>()
            if (kemasan > 0 || kecil <= 0.0) parts.add("$kemasan kemasan")
            if (kecil > 0.0) parts.add("${angka(kecil)} $satuan")
            parts.joinToString(" + ")
        } else {
            "${angka(kecil)} $satuan"
        }
    }
}

@Composable
fun KyfeinCard(
    modifier: Modifier = Modifier,
    borderColor: Color = KyfeinColors.Border,
    containerColor: Color = KyfeinColors.Surface,
    contentPadding: Int = 16,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(contentPadding.dp), content = content)
    }
}

@Composable
fun StatusBadge(
    text: String,
    bgColor: Color,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = bgColor,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeBg: Color = KyfeinColors.SuccessBadgeBg,
    badgeFg: Color = KyfeinColors.SuccessBadgeText,
    valueColor: Color = KyfeinColors.TextDark
) {
    KyfeinCard(modifier = modifier, contentPadding = 14) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(iconTint.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            if (!badgeText.isNullOrBlank()) {
                StatusBadge(badgeText, badgeBg, badgeFg)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            fontSize = 11.sp,
            color = KyfeinColors.TextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    KyfeinCard(modifier = modifier, contentPadding = 24) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = KyfeinColors.TextMuted, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = KyfeinColors.TextDark)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 12.5.sp, color = KyfeinColors.TextMuted)
        }
    }
}
