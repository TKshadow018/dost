package com.snigtus.dost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun LanguageSetupScreen(
    appLanguage: AppLanguage,
    chatLanguage: AppLanguage,
    onAppLanguageChange: (AppLanguage) -> Unit,
    onChatLanguageChange: (AppLanguage) -> Unit,
    onContinue: () -> Unit
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Dost", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(
                LocalizedText.LANGUAGE_SETUP_TITLE.resolve(appLanguage),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                LocalizedText.LANGUAGE_SETUP_DESCRIPTION.resolve(appLanguage),
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            Text(
                LocalizedText.APP_LANGUAGE_LABEL.resolve(appLanguage),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium
            )
            AppLanguageSelector(selected = appLanguage, onSelect = onAppLanguageChange)
            Spacer(Modifier.height(20.dp))
            Text(
                LocalizedText.CHAT_LANGUAGE_LABEL.resolve(appLanguage),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium
            )
            AppLanguageSelector(selected = chatLanguage, onSelect = onChatLanguageChange)
            Spacer(Modifier.height(28.dp))
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                Text(LocalizedText.CONTINUE.resolve(appLanguage))
            }
        }
    }
}
