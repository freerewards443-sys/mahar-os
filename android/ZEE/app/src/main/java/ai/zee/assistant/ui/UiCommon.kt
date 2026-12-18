package ai.zee.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** ZEE premium theme colors (dark navy/black + cyan glow; light variant supported). */
class ZeeColors(val dark: Boolean) {
    val bg: Color = if (dark) Color(0xFF020617) else Color(0xFFEFF6FF)
    val panel: Color = if (dark) Color(0xFF0B1E3A) else Color(0xFFFFFFFF)
    val panelAlt: Color = if (dark) Color(0xFF0F2A52) else Color(0xFFDBEAFE)
    val text: Color = if (dark) Color(0xFFE0FAFF) else Color(0xFF0B1E3A)
    val muted: Color = if (dark) Color(0xFF93C5FD) else Color(0xFF475569)
    val accent: Color = ZeeCyan
    val accent2: Color = ZeeBlue
    val border: Color = if (dark) Color(0xFF155E75) else Color(0xFFBAE6FD)
}

@Composable
fun ZeeCard(c: ZeeColors, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(listOf(c.panel, c.panelAlt))
            )
            .border(1.dp, c.border, RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) { Column { content() } }
}

@Composable
fun SectionTitle(c: ZeeColors, title: String, subtitle: String = "") {
    Text(title, color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    if (subtitle.isNotEmpty()) {
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = c.muted, fontSize = 13.sp)
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
fun ZeeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true
) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) ZeeBlue else Color(0xFF164E63),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF334155),
            disabledContentColor = Color(0xFF94A3B8)
        )
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun ChipRow(c: ZeeColors, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    ) {
        options.forEach { opt ->
            val isSel = opt == selected
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(RoundedCornerShape(50.dp))
                    .background(if (isSel) ZeeBlue else c.panelAlt)
                    .border(1.dp, if (isSel) ZeeCyan else c.border, RoundedCornerShape(50.dp))
                    .clickable { onSelect(opt) }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    opt, fontSize = 13.sp,
                    color = if (isSel) Color.White else c.text,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
fun ZeeField(
    c: ZeeColors,
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    password: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine, minLines = minLines,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Text
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.text, unfocusedTextColor = c.text,
            focusedBorderColor = ZeeCyan, unfocusedBorderColor = c.border,
            focusedLabelColor = ZeeCyan, unfocusedLabelColor = c.muted,
            cursorColor = ZeeCyan,
            focusedContainerColor = c.panel, unfocusedContainerColor = c.panel
        )
    )
}

@Composable
fun StatCard(c: ZeeColors, label: String, value: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.panel)
            .border(1.dp, c.border, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Column {
            Text(label, color = c.muted, fontSize = 11.sp)
            Spacer(Modifier.height(2.dp))
            Text(value, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun HSpacer(w: Int = 8) = Spacer(Modifier.width(w.dp))
@Composable
fun VSpacer(h: Int = 12) = Spacer(Modifier.height(h.dp))
