package com.example.salleuxtracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.salleuxtracker.R
import com.example.salleuxtracker.data.SetType
import com.example.salleuxtracker.data.formatClock
import com.example.salleuxtracker.ui.theme.Accent
import com.example.salleuxtracker.ui.theme.FieldColor
import com.example.salleuxtracker.ui.theme.Gold

private val restOptions = listOf(0, 30, 45, 60, 75, 90, 105, 120, 150, 180, 210, 240, 300)
private fun restLabel(seconds: Int) = if (seconds == 0) "désactivé" else formatClock(seconds.toLong())

@Composable
fun RestMenu(seconds: Int, label: String = "Repos", onChange: (Int) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }, contentPadding = PaddingValues(0.dp)) {
        AppIcon(R.drawable.ic_timer, null, Modifier.padding(end = 6.dp).size(18.dp))
        Text("$label : ${restLabel(seconds)}")
    }
    DropdownMenu(open, { open = false }) {
        restOptions.forEach { DropdownMenuItem({ Text(restLabel(it)) }, { open = false; onChange(it) }) }
    }
}

/** Numéro de la série (ou lettre de son type) ; toucher pour changer le type ou supprimer. */
@Composable
fun SetBadge(types: List<SetType>, index: Int, onType: (SetType) -> Unit, onDelete: () -> Unit) = Box {
    var menu by remember { mutableStateOf(false) }
    val type = types[index]
    // Comme dans Hevy, l'échauffement ne compte pas dans la numérotation.
    val number = types.take(index + 1).count { it != SetType.WARMUP }
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Type de série") { menu = true },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            type.short.ifEmpty { "$number" }, style = MaterialTheme.typography.titleMedium,
            color = when (type) {
                SetType.NORMAL -> MaterialTheme.colorScheme.onSurface
                SetType.WARMUP -> Gold
                SetType.DROP -> Accent
                SetType.FAILURE -> MaterialTheme.colorScheme.error
            },
        )
    }
    DropdownMenu(menu, { menu = false }) {
        // « À l'échec » n'est plus proposé ; il reste lisible sur les séances déjà faites.
        (SetType.entries - SetType.FAILURE).forEach {
            DropdownMenuItem(
                { Text(it.label, color = if (it == type) Accent else MaterialTheme.colorScheme.onSurface) },
                { menu = false; onType(it) },
            )
        }
        HorizontalDivider()
        DropdownMenuItem({ Text("Supprimer la série", color = MaterialTheme.colorScheme.error) }, { menu = false; onDelete() })
    }
}

@Composable
fun HeaderCell(text: String, modifier: Modifier) = Text(
    text, modifier, textAlign = TextAlign.Center,
    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

private val decimalInput = Regex("""\d{0,4}([.,]\d{0,2})?""")
private val integerInput = Regex("""\d{0,3}""")

@Composable
fun NumberField(
    value: String, placeholder: String, description: String, decimal: Boolean,
    modifier: Modifier, onChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    // Hors saisie, la base fait foi ; pendant la saisie, on ne touche pas au texte de l'utilisateur.
    LaunchedEffect(value, focused) {
        if (!focused) field = TextFieldValue(value)
    }
    // À la prise de focus seulement : resélectionner pendant la frappe effacerait les chiffres déjà tapés.
    LaunchedEffect(focused) {
        if (focused) field = field.copy(selection = TextRange(0, field.text.length))
    }
    val style = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    BasicTextField(
        field,
        {
            if ((if (decimal) decimalInput else integerInput).matches(it.text)) {
                val changed = it.text != field.text
                field = it
                if (changed) onChange(it.text)
            }
        },
        modifier.padding(horizontal = 4.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = description },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = if (decimal) ImeAction.Next else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        decorationBox = { inner ->
            Box(
                Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(FieldColor),
                contentAlignment = Alignment.Center,
            ) {
                if (field.text.isEmpty()) {
                    Text(placeholder, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f))
                }
                inner()
            }
        },
    )
}

/** Texte libre discret, enregistré au fil de la frappe. [id] identifie l'élément annoté. */
@Composable
fun NoteField(id: Any, value: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var text by remember(id) { mutableStateOf(value) }
    val style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface)
    BasicTextField(
        text, { text = it; onChange(it) },
        modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        textStyle = style, cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box(Modifier.padding(vertical = 8.dp)) {
                if (text.isEmpty()) Text(placeholder, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        },
    )
}
