package com.zero.todo.feature.execute

import com.zero.todo.core.designsystem.ZeroDimens
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerTop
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
    val colors = ZeroTheme.colors
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
        containerColor = colors.surfaceElevated,
        contentColor = colors.textPrimary
    ) {
        AtlasMapSettingsContent(
            settings = settings,
            initialProviderConfig = initialProviderConfig,
            onDismiss = onDismiss,
            onSave = {
                if (settings.amapPrivacyAccepted && !it.amapPrivacyAccepted) revokeAtlasAmapPrivacy(context)
                onSave(it)
            },
            modifier = Modifier.widthIn(max = ExecuteMaxContentWidth).fillMaxWidth()
                .navigationBarsPadding().imePadding()
        )
    }
}

@Composable
internal fun AtlasMapSettingsContent(
    settings: AtlasMapSettings,
    onDismiss: () -> Unit,
    onSave: (AtlasMapSettings) -> Unit,
    modifier: Modifier = Modifier,
    initialProviderConfig: AtlasMapProvider? = null
) {
    var config by remember(initialProviderConfig) {
        mutableStateOf(initialProviderConfig?.takeUnless { it == AtlasMapProvider.GOOGLE_MAPS })
    }
    var overview by remember(settings) { mutableStateOf(settings) }
    var details by remember(settings, config) { mutableStateOf(overview) }
    val draft = if (config == null) overview else details
    val validToken = AtlasMapSettings.acceptsMapboxToken(draft.mapboxToken)
    val validAmapKey = draft.amapKey.isBlank() || AtlasMapSettings.acceptsAmapKey(draft.amapKey)
    val supported = remember { isAtlasAmapSupported() }
    val colors = ZeroTheme.colors
    BackHandler {
        if (config == null) onDismiss() else config = null
    }

    Column(modifier = modifier.padding(horizontal = ZeroDimens.PaneGutter)) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (config != null) {
                IconButton(onClick = { config = null }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.map_settings_back)
                    )
                }
            }
            Text(
                stringResource(config?.labelRes ?: R.string.atlas_map_settings),
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
        }
        key(config) {
            Column(
                modifier = Modifier.weight(1f, fill = false).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (config) {
                    null, AtlasMapProvider.GOOGLE_MAPS -> MapSettingsOverview(
                        draft = overview,
                        onChange = { overview = it },
                        onConfigure = { config = it },
                        amapSupported = supported
                    )
                    AtlasMapProvider.MAPBOX -> MapboxSettings(
                        draft = details,
                        onChange = { details = it },
                        invalidToken = details.mapboxToken.isNotBlank() && !validToken
                    )
                    AtlasMapProvider.AMAP -> AmapSettings(
                        draft = details,
                        onChange = { details = it },
                        supported = supported,
                        invalidKey = !validAmapKey
                    )
                }
            }
        }
        Button(
            enabled = validAmapKey && (draft.mapboxToken.isBlank() || validToken),
            onClick = { onSave(draft.copy(mapboxToken = draft.mapboxToken.trim(), amapKey = draft.amapKey.trim())) },
            modifier = Modifier.align(Alignment.End).padding(vertical = 8.dp).heightIn(min = 48.dp)
        ) {
            Text(stringResource(R.string.action_save))
        }
    }
}

@Composable
private fun MapSettingsOverview(
    draft: AtlasMapSettings,
    onChange: (AtlasMapSettings) -> Unit,
    onConfigure: (AtlasMapProvider) -> Unit,
    amapSupported: Boolean
) {
    val colors = ZeroTheme.colors
    Text(
        stringResource(R.string.map_settings_default_provider),
        style = MaterialTheme.typography.labelMedium,
        color = colors.textSecondary
    )
    Column(
        modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(colors.surface)
            .hairlineBorder().selectableGroup()
    ) {
        AtlasMapProvider.entries.forEachIndexed { index, provider ->
            val status = when (provider) {
                AtlasMapProvider.GOOGLE_MAPS -> R.string.map_settings_bundled
                AtlasMapProvider.MAPBOX -> credentialStatus(AtlasMapSettings.acceptsMapboxToken(draft.mapboxToken))
                AtlasMapProvider.AMAP -> if (amapSupported) {
                    credentialStatus(draft.amapPrivacyAccepted && draft.effectiveAmapKey(BuildConfig.AMAP_API_KEY) != null)
                } else {
                    R.string.map_settings_unavailable
                }
            }
            val label = stringResource(provider.labelRes)
            val selected = draft.provider == provider
            Row(
                modifier = if (index == 0) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().hairlineDividerTop(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapRadioRow(
                    label = label,
                    status = stringResource(status),
                    selected = selected,
                    onSelect = { onChange(draft.copy(provider = provider)) },
                    modifier = Modifier.weight(1f)
                )
                if (provider != AtlasMapProvider.GOOGLE_MAPS) {
                    val configureLabel = stringResource(R.string.map_settings_configure_provider, label)
                    TextButton(
                        onClick = { onConfigure(provider) },
                        modifier = Modifier.padding(end = 6.dp).heightIn(min = 48.dp)
                            .semantics { contentDescription = configureLabel }
                    ) {
                        Text(stringResource(R.string.map_settings_configure))
                    }
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(colors.surface).hairlineBorder()
            .heightIn(min = 52.dp)
            .toggleable(draft.autoAmapInMainland, role = Role.Switch, onValueChange = {
                onChange(draft.copy(autoAmapInMainland = it))
            })
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.map_settings_amap_automatic),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = draft.autoAmapInMainland, onCheckedChange = null)
    }
    Text(
        stringResource(R.string.map_settings_navigation_hint),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary
    )
}

private fun credentialStatus(configured: Boolean): Int =
    if (configured) R.string.map_settings_configured else R.string.map_settings_not_configured

@Composable
private fun MapboxSettings(draft: AtlasMapSettings, onChange: (AtlasMapSettings) -> Unit, invalidToken: Boolean) {
    val colors = ZeroTheme.colors
    Text(
        stringResource(R.string.atlas_map_style),
        style = MaterialTheme.typography.labelMedium,
        color = colors.textSecondary
    )
    Column(
        modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(colors.surface)
            .hairlineBorder().selectableGroup()
    ) {
        AtlasMapStyle.entries.forEachIndexed { index, style ->
            MapRadioRow(
                label = stringResource(
                    if (style == AtlasMapStyle.STANDARD) R.string.atlas_map_standard else R.string.atlas_map_satellite
                ),
                selected = draft.mapboxStyle == style,
                onSelect = { onChange(draft.copy(mapboxStyle = style)) },
                modifier = if (index == 0) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().hairlineDividerTop()
            )
        }
    }
    MapCredentialField(
        value = draft.mapboxToken,
        onChange = { onChange(draft.copy(mapboxToken = it)) },
        label = stringResource(R.string.atlas_mapbox_public_token),
        hint = stringResource(R.string.atlas_mapbox_token_hint),
        error = invalidToken
    )
}

@Composable
private fun AmapSettings(
    draft: AtlasMapSettings,
    onChange: (AtlasMapSettings) -> Unit,
    supported: Boolean,
    invalidKey: Boolean
) {
    val colors = ZeroTheme.colors
    val uriHandler = LocalUriHandler.current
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
    ) { onChange(draft.copy(amapPrivacyAccepted = it)) }
    MapCredentialField(
        value = draft.amapKey,
        onChange = { onChange(draft.copy(amapKey = it)) },
        label = stringResource(R.string.atlas_amap_key),
        hint = stringResource(
            if (AtlasMapSettings.acceptsAmapKey(BuildConfig.AMAP_API_KEY)) {
                R.string.map_settings_amap_bundled_hint
            } else {
                R.string.atlas_amap_key_hint
            },
            BuildConfig.APPLICATION_ID
        ),
        error = invalidKey
    )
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
private fun MapRadioRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null
) {
    val colors = ZeroTheme.colors
    Row(
        modifier = modifier.heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
            if (status != null) {
                Text(status, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            }
        }
    }
}
