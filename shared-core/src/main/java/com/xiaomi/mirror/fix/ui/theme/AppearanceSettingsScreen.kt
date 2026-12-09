package com.xiaomi.mirror.fix.ui.theme

import androidx.compose.runtime.Composable
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSubpageScaffold
import com.xiaomi.mirror.fix.ui.layout.LocalIsWideScreen
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

@Composable
fun AppearanceSettingsScreen(
    appearance: UiAppearanceConfig,
    onUpdateAppearance: (UiAppearanceConfig) -> Unit,
    onBack: () -> Unit
) {
    val isDark = LocalAppDarkMode.current
    val isWideScreen = LocalIsWideScreen.current
    val shaderSupported = isRuntimeShaderSupported()
    val dialogsState = rememberAppearanceDialogsState(
        appearance = appearance,
        onUpdateAppearance = onUpdateAppearance
    )

    AdaptiveSubpageScaffold(
        title = "外观与交互",
        onBack = onBack,
        dialogs = {
            AppearanceDialogs(
                appearance = appearance,
                onUpdateAppearance = onUpdateAppearance,
                state = dialogsState
            )
        }
    ) {
        appearanceSettingsItems(
            appearance = appearance,
            isDark = isDark,
            isWideScreen = isWideScreen,
            shaderSupported = shaderSupported,
            dialogsState = dialogsState,
            onUpdateAppearance = onUpdateAppearance
        )
    }
}
