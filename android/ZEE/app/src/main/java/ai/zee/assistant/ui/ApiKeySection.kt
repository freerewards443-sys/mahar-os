package ai.zee.assistant.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ai.zee.assistant.ai.OnlineAi
import ai.zee.assistant.security.SecureKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * API key setup — Mahar AI pattern: user pastes their OWN key
 * (Gemini / Groq / OpenRouter), stored Keystore-encrypted, masked after
 * saving, test-connection with honest result, fallback chain.
 */
@Composable
fun ApiKeySection(ctrl: ZeeController, c: ZeeColors) {
    var provider by remember { mutableStateOf(ctrl.store.aiProvider) }
    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(ctrl.store.modelFor(provider)) }
    var refresh by remember { mutableStateOf(0) }
    var testResult by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    val hasKey = remember(provider, refresh) { SecureKey.has(ctrl.context, provider) }

    Text(
        "Online AI Brain — Apni API Key (Mahar AI ki tarah)",
        color = c.text, fontWeight = FontWeight.Bold, fontSize = 16.sp
    )
    VSpacer(4)
    Text(
        "Key aapki apni hai, sirf is phone mein encrypted (Android Keystore) save hoti hai. " +
        "Bina key ke bhi offline commands (apps, torch, battery, gaming, reminders) chalte hain. " +
        "Key lagane se ZEE har sawal ka online AI jawab degi. Primary provider fail ho to dusri saved key khud try hogi (fallback).",
        color = c.muted, fontSize = 13.sp
    )
    VSpacer(10)
    ChipRow(
        c,
        OnlineAi.PROVIDERS.map { OnlineAi.providerName(it) },
        OnlineAi.providerName(provider)
    ) { name ->
        provider = OnlineAi.PROVIDERS.first { OnlineAi.providerName(it) == name }
        modelInput = ctrl.store.modelFor(provider)
        keyInput = ""; testResult = ""
    }
    VSpacer(10)
    if (hasKey) {
        Text(
            "✓ ${OnlineAi.providerName(provider)} key saved hai (•••••••• encrypted, dobara nahi dikhayi jati)",
            color = ZeeCyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
        )
        VSpacer(8)
    }
    ZeeField(
        c, keyInput, { keyInput = it },
        if (hasKey) "Nayi key paste karein (purani badal jayegi)" else "${OnlineAi.providerName(provider)} API key paste karein",
        password = true
    )
    VSpacer(8)
    ZeeField(c, modelInput, { modelInput = it }, "Model (default free model theek hai)")
    VSpacer(10)
    Row(Modifier.fillMaxWidth()) {
        ZeeButton("Key Save Karein", onClick = {
            if (keyInput.isNotBlank()) {
                SecureKey.save(ctrl.context, provider, keyInput)
                keyInput = ""
            }
            ctrl.store.setModel(provider, modelInput)
            ctrl.store.aiProvider = provider
            refresh++
            testResult = "Save ho gaya. Ab \"Test Connection\" dabayein."
        }, modifier = Modifier.weight(1f))
        HSpacer(8)
        ZeeButton(
            if (testing) "Testing..." else "Test Connection",
            onClick = {
                testing = true; testResult = ""
                ctrl.scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        OnlineAi.testConnection(ctrl.context, ctrl.store, provider)
                    }
                    testing = false
                    testResult = result
                }
            },
            modifier = Modifier.weight(1f), primary = false, enabled = !testing
        )
    }
    VSpacer(8)
    Row(Modifier.fillMaxWidth()) {
        ZeeButton("Free Key Kahan Se Milegi?", onClick = {
            try {
                ctrl.context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(OnlineAi.keyPageUrl(provider)))
                )
            } catch (e: Exception) { testResult = "Browser nahi khula." }
        }, modifier = Modifier.weight(1f), primary = false)
        if (hasKey) {
            HSpacer(8)
            ZeeButton("Key Remove", onClick = {
                ctrl.askApproval("${OnlineAi.providerName(provider)} ki saved API key remove kar dein?") {
                    SecureKey.clear(ctrl.context, provider)
                    refresh++
                    testResult = "Key remove kar di."
                }
            }, modifier = Modifier.weight(1f), primary = false)
        }
    }
    if (testResult.isNotEmpty()) {
        VSpacer(8)
        Text(testResult, color = c.text, fontSize = 13.sp)
    }
    VSpacer(6)
    val savedList = OnlineAi.PROVIDERS.filter { SecureKey.has(ctrl.context, it) }
        .joinToString(", ") { OnlineAi.providerName(it) }
    Text(
        "Saved keys: ${if (savedList.isEmpty()) "koi nahi (offline mode)" else savedList} • " +
        "Primary: ${OnlineAi.providerName(ctrl.store.aiProvider)}",
        color = c.muted, fontSize = 12.sp
    )
}
