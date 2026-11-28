package com.zero.todo.feature.execute

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.domain.model.AtlasMapProvider
import com.zero.todo.domain.model.AtlasMapSettings
import com.zero.todo.domain.model.AtlasMapStyle

internal val AtlasMapProvider.labelRes: Int
    get() = when (this) {
        AtlasMapProvider.GOOGLE_MAPS -> R.string.atlas_map_google
        AtlasMapProvider.MAPBOX -> R.string.atlas_map_mapbox
        AtlasMapProvider.AMAP -> R.string.atlas_amap_title
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AtlasMapSettingsSheet(
    settings: AtlasMapSettings,
    onSave: (AtlasMapSettings) -> Unit,
    onDismiss: () -> Unit,
    initialProviderConfig: AtlasMapProvider? = null
) {
    var draft by remember(settings) { mutableStateOf(settings) }
    var config by remember { mutableStateOf(initialProviderConfig) }
    val validToken = AtlasMapSettings.acceptsMapboxToken(draft.mapboxToken)
    val validAmapKey = draft.amapKey.isBlank() || AtlasMapSettings.acceptsAmapKey(draft.amapKey)
    val supported = remember { isAtlasAmapSupported() }
    val readyAmap = draft.amapPrivacyAccepted && draft.effectiveAmapKey(BuildConfig.AMAP_API_KEY) != null
    val colors = ZeroTheme.colors
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier.widthIn(max = ExecuteMaxContentWidth).fillMaxWidth()
                .navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.atlas_map_settings), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.map_settings_scope),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Column(Modifier.selectableGroup()) {
                AtlasMapProvider.entries.forEach { provider ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AtlasMapOption(
                            label = stringResource(provider.labelRes),
                            selected = draft.provider == provider,
                            onSelect = {
                                draft = draft.copy(provider = provider)
                                config = provider.takeUnless { it == AtlasMapProvider.GOOGLE_MAPS }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        when (provider) {
                            AtlasMapProvider.GOOGLE_MAPS -> Text(
                                stringResource(R.string.map_settings_bundled),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(end = 12.dp)
                            )
                            else -> TextButton(
                                onClick = { config = if (config == provider) null else provider },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                val ready = if (provider == AtlasMapProvider.MAPBOX) validToken else readyAmap
                                Text(stringResource(if (ready) R.string.map_settings_configured else R.string.map_settings_configure))
                            }
                        }
                    }
                    if (config == provider && provider == AtlasMapProvider.MAPBOX) {
                        MapCredentialField(
                            draft.mapboxToken,
                            { draft = draft.copy(mapboxToken = it) },
                            stringResource(R.string.atlas_mapbox_public_token),
                            stringResource(R.string.atlas_mapbox_token_hint),
                            draft.mapboxToken.isNotBlank() && !validToken
                        )
                        Text(
                            stringResource(R.string.atlas_map_style),
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Column(Modifier.selectableGroup()) {
                            AtlasMapStyle.entries.forEach { style ->
                                AtlasMapOption(
                                    stringResource(if (style == AtlasMapStyle.STANDARD) R.string.atlas_map_standard else R.string.atlas_map_satellite),
                                    selected = draft.mapboxStyle == style,
                                    onSelect = { draft = draft.copy(mapboxStyle = style) }
                                )
                            }
                        }
                    }
                    if (config == provider && provider == AtlasMapProvider.AMAP) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(if (supported) R.string.atlas_amap_privacy_detail else R.string.map_settings_amap_unsupported),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            TextButton(
                                onClick = { uriHandler.openUri("https://lbs.amap.com/pages/privacy/") },
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Text(stringResource(R.string.atlas_amap_privacy_policy))
                            }
                            MapSettingsCheck(
                                stringResource(R.string.atlas_amap_consent),
                                draft.amapPrivacyAccepted
                            ) { draft = draft.copy(amapPrivacyAccepted = it) }
                            MapCredentialField(
                                draft.amapKey,
                                { draft = draft.copy(amapKey = it) },
                                stringResource(R.string.atlas_amap_key),
                                stringResource(
                                    if (AtlasMapSettings.acceptsAmapKey(BuildConfig.AMAP_API_KEY)) {
                                        R.string.map_settings_amap_bundled_hint
                                    } else {
                                        R.string.atlas_amap_key_hint
                                    },
                                    BuildConfig.APPLICATION_ID
                                ),
                                !validAmapKey
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = colors.hairlineBorder, thickness = 0.5.dp)
            MapSettingsCheck(
                stringResource(R.string.map_settings_amap_automatic),
                draft.autoAmapInMainland
            ) { draft = draft.copy(autoAmapInMainland = it) }
            Text(
                stringResource(R.string.map_settings_navigation_hint),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
            Button(
                enabled = validAmapKey && (draft.mapboxToken.isBlank() || validToken),
                onClick = {
                    if (settings.amapPrivacyAccepted && !draft.amapPrivacyAccepted) revokeAtlasAmapPrivacy(context)
                    onSave(draft.copy(mapboxToken = draft.mapboxToken.trim(), amapKey = draft.amapKey.trim()))
                },
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }
}

@Composable
private fun MapCredentialField(value: String, onChange: (String) -> Unit, label: String, hint: String, error: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = { Text(hint) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        isError = error,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun MapSettingsCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AtlasMapOption(label: String, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
