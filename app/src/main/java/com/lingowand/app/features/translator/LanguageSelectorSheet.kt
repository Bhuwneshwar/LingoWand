package com.lingowand.app.features.translator

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.Language

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSelectorSheet(
    title: String,
    selectedCode: String,
    allowAutoDetect: Boolean,
    onSelect: (Language) -> Unit,
    onDismiss: () -> Unit,
) {
    val priority = buildList {
        if (allowAutoDetect) add(Language.AutoDetect)
        addAll(LanguageRegistry.priorityLanguages)
    }
    val additional = LanguageRegistry.supportedLanguages.filterNot { it.isCorePriority }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Text(
                    text = "PRIORITY LANGUAGES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            items(priority, key = { it.code }) { language ->
                LanguageOptionRow(
                    language = language,
                    isSelected = language.code == selectedCode,
                    onClick = {
                        onSelect(language)
                        onDismiss()
                    },
                )
            }
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "ADDITIONAL LANGUAGES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            items(additional, key = { it.code }) { language ->
                LanguageOptionRow(
                    language = language,
                    isSelected = language.code == selectedCode,
                    onClick = {
                        onSelect(language)
                        onDismiss()
                    },
                )
            }
            item {
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun LanguageOptionRow(
    language: Language,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val capabilitySummary = buildString {
        if (language.code == Language.AUTO_DETECT_CODE) {
            append("Identify script & language on-device")
        } else {
            append(language.nativeName)
            append(" · ")
            append(language.scriptFamily.displayName)
            if (!language.mlKitTranslationSupported) {
                append(" · Translation pack pending")
            }
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = language.displayName,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = capabilitySummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
