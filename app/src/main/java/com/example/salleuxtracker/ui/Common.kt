package com.example.salleuxtracker.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.salleuxtracker.R
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.CardColor
import com.example.salleuxtracker.ui.theme.OnPrimary
import com.example.salleuxtracker.ui.theme.Primary
import com.example.salleuxtracker.ui.theme.PrimaryDark
import com.example.salleuxtracker.ui.theme.PrimaryDeep
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Halo vert en haut de l'écran, derrière un Scaffold transparent. */
@Composable
fun Modifier.glow(): Modifier {
    val color = colorResource(R.color.glow)
    return drawBehind {
        drawRect(
            Brush.radialGradient(
                listOf(color.copy(alpha = .28f), color.copy(alpha = 0f)),
                center = Offset(size.width * .85f, 0f), radius = size.width * .9f,
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    @DrawableRes backIcon: Int = R.drawable.ic_back,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    glow: Boolean = true,
    content: @Composable (PaddingValues) -> Unit,
) = Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(if (glow) Modifier.glow() else Modifier)) {
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            if (title.isNotEmpty() || onBack != null) TopAppBar(
                title = {
                    Text(
                        title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = { if (onBack != null) IconButton(onBack) { AppIcon(backIcon, "Retour") } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

@Composable
fun AppIcon(@DrawableRes icon: Int, description: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(icon), description, modifier, tint)

private val cardShape = RoundedCornerShape(20.dp)

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(cardShape).background(CardColor)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp),
    content = content,
)

/** Carte mise en avant, en dégradé vert forêt. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(cardShape)
        .background(Brush.linearGradient(listOf(PrimaryDark, PrimaryDeep, colorResource(R.color.primary_soft))))
        .border(1.dp, OnPrimary.copy(alpha = .08f), cardShape).padding(18.dp),
    content = content,
)

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) = Row(
    modifier.alpha(if (enabled) 1f else .4f).clip(CircleShape)
        .background(Brush.horizontalGradient(listOf(colorResource(R.color.primary_start), Primary, colorResource(R.color.primary_end))))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    CompositionLocalProvider(LocalContentColor provides OnPrimary) {
        icon?.let { AppIcon(it, null, Modifier.size(20.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, onClick: () -> Unit) = Row(
    modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    icon?.let { AppIcon(it, null, Modifier.size(20.dp), Accent) }
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

/** Action secondaire : simple contour. */
@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, onClick: () -> Unit) = Row(
    modifier.clip(CircleShape).border(1.5.dp, Accent.copy(alpha = .5f), CircleShape)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    icon?.let { AppIcon(it, null, Modifier.size(20.dp), Accent) }
    Text(text, style = MaterialTheme.typography.labelLarge, color = Accent, maxLines = 1)
}

/** Bouton officiel de Google (thème clair) : logo, couleurs et police sont imposés par sa charte. */
@Composable
fun GoogleButton(modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Row(
    modifier.alpha(if (enabled) 1f else .4f).clip(CircleShape).background(colorResource(R.color.google_background))
        .border(1.dp, colorResource(R.color.google_outline), CircleShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    Image(painterResource(R.drawable.ic_google), null, Modifier.size(20.dp))
    Text("Se connecter avec Google", color = colorResource(R.color.google_text), fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1)
}

@Composable
fun IconBadge(@DrawableRes icon: Int) = Box(
    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(PrimaryDark), contentAlignment = Alignment.Center,
) { AppIcon(icon, null, tint = Accent) }

/** Logo Google, sur le fond clair que demande sa charte. */
@Composable
fun GoogleBadge() = Box(
    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(colorResource(R.color.google_background)), contentAlignment = Alignment.Center,
) { Image(painterResource(R.drawable.ic_google), null, Modifier.size(24.dp)) }

@Composable
fun Pill(text: String) = Text(
    text, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp, 4.dp),
    style = MaterialTheme.typography.labelSmall, color = Accent,
)

@Composable
fun MenuButton(description: String, items: List<Pair<String, () -> Unit>>, disabled: Set<String> = emptySet()) = Box {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }) { AppIcon(R.drawable.ic_more, description, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    DropdownMenu(open, { open = false }) {
        items.forEach { (label, action) -> DropdownMenuItem({ Text(label) }, { open = false; action() }, enabled = label !in disabled) }
    }
}

@Composable
fun ConfirmDialog(
    title: String, text: String, confirm: String,
    onDismiss: () -> Unit, dismiss: String = "Annuler", onConfirm: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm) } },
    dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
)

/** Demande un nom. */
@Composable
fun NameDialog(
    title: String, confirm: String, initial: String = "", onDismiss: () -> Unit, label: String = "Nom", dismiss: String = "Annuler", onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) },
        confirmButton = { TextButton({ onDismiss(); onConfirm(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
    )
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth().padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleMedium)
}

/** Horloge qui recompose régulièrement l'appelant. */
@Composable
fun rememberNow(periodMs: Long, clock: () -> Long): Long {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = clock()
            delay(periodMs)
        }
    }
    return now
}

fun formatDate(millis: Long, pattern: String = "EEEE d MMMM, HH:mm"): String =
    DateTimeFormatter.ofPattern(pattern, Locale.FRENCH).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
        .replaceFirstChar { it.titlecase(Locale.FRENCH) }

fun formatDuration(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${"%02d".format(minutes % 60)}" else "$minutes min"
}

fun formatVolume(kg: Double): String = "%,.0f kg".format(Locale.FRANCE, kg)
