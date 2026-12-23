package dev.wearcam.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.wearcam.remote.design.WearCamColors
import dev.wearcam.remote.design.WearCamDimens

/** Layar lebar (HP terbuka) tidak membuat baris dan tombol ikut melar. */
private val CONTENT_WIDTH = 480.dp

/** Isi bisa digulir, [bottom] menempel di bawah; lebar isi paling besar 480dp dan di tengah. */
@Composable
fun Page(
    title: String?,
    bottom: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(WearCamDimens.PhonePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .weight(1f)
                .widthIn(max = CONTENT_WIDTH)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            title?.let { Text(it, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = WearCamColors.Text) }
            content()
        }
        Column(
            Modifier.widthIn(max = CONTENT_WIDTH).fillMaxWidth().padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = bottom,
        )
    }
}

@Composable
fun Note(text: String) = Text(text, fontSize = 15.sp, color = WearCamColors.Muted)

@Composable
fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WearCamDimens.Corner))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Satu baris setelan yang bisa diketuk: nama di kiri, keadaannya di kanan. */
@Composable
fun SettingRow(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WearCamDimens.Corner))
            .background(WearCamColors.Panel)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = WearCamColors.Text)
        Text(value, Modifier.weight(1f), fontSize = 14.sp, color = WearCamColors.Muted, textAlign = TextAlign.End)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Button(
        onClick,
        Modifier.fillMaxWidth().heightIn(min = WearCamDimens.PhoneButton),
        enabled = enabled,
        shape = RoundedCornerShape(WearCamDimens.Corner),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick,
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(WearCamDimens.Corner),
    ) { Text(text, color = WearCamColors.Text, textAlign = TextAlign.Center) }
}
