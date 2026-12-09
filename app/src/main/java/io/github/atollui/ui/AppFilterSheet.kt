package io.github.atollui.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.atollui.config.IslandConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.extra.SuperBottomSheet
import top.yukonga.miuix.kmp.extra.SuperCheckbox
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AppSelectionBottomSheet(
    show: MutableState<Boolean>,
    title: String,
    selectedPackages: Set<String>,
    repository: ConfigRepository,
    onSelectionChanged: (Set<String>) -> Unit,
) {
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val searchState = rememberTextFieldState()

    LaunchedEffect(show.value) {
        if (show.value && apps.isEmpty()) {
            loading = true
            apps = withContext(Dispatchers.IO) {
                repository.loadInstalledApps()
            }
            loading = false
        }
    }

    val query = searchState.text.toString().trim().lowercase()
    val filtered = remember(apps, query) {
        if (query.isEmpty()) apps
        else apps.filter {
            it.label.lowercase().contains(query) || it.packageName.lowercase().contains(query)
        }
    }

    SuperBottomSheet(
        show = show.value,
        title = title,
        onDismissRequest = { show.value = false },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp, max = 520.dp),
        ) {
            TextField(
                state = searchState,
                label = "搜索应用名称或包名",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (loading) "正在读取已安装应用..." else "共 ${filtered.size} 个应用（已选 ${selectedPackages.size}）",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                if (selectedPackages.isNotEmpty()) {
                    Button(
                        onClick = { onSelectionChanged(emptySet()) },
                        colors = ButtonDefaults.buttonColors(),
                        minHeight = 30.dp,
                    ) {
                        Text(text = "清空已选", style = MiuixTheme.textStyles.footnote1)
                    }
                }
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in selectedPackages
                    SuperCheckbox(
                        title = app.label,
                        summary = app.packageName,
                        checked = checked,
                        onCheckedChange = { isChecked ->
                            val next = selectedPackages.toMutableSet()
                            if (isChecked) next.add(app.packageName) else next.remove(app.packageName)
                            onSelectionChanged(next)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun AppFilterBottomSheet(
    show: MutableState<Boolean>,
    config: IslandConfig,
    repository: ConfigRepository,
    onUpdateConfig: (IslandConfig) -> Unit,
) {
    AppSelectionBottomSheet(
        show = show,
        title = if (config.filterMode == "whitelist") "白名单应用" else "黑名单应用",
        selectedPackages = config.filteredPackages,
        repository = repository,
        onSelectionChanged = { next ->
            onUpdateConfig(config.copy(filteredPackages = next))
        },
    )
}
