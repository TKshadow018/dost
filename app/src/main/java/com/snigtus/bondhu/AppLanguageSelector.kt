package com.snigtus.dost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun AppLanguageSelector(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AppLanguage.entries.toList().chunked(3).forEach { languages ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start)
            ) {
                languages.forEach { option ->
                    val contentPadding = if (compact) {
                        androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    } else {
                        androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    }
                    val label: @Composable () -> Unit = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LanguageFlagIcon(option, Modifier.size(width = 20.dp, height = 13.dp))
                            Text(option.nativeName, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (option == selected) {
                        Button(
                            onClick = { onSelect(option) },
                            contentPadding = contentPadding,
                            content = { label() }
                        )
                    } else {
                        OutlinedButton(
                            onClick = { onSelect(option) },
                            contentPadding = contentPadding,
                            content = { label() }
                        )
                    }
                }
            }
        }
    }
}
