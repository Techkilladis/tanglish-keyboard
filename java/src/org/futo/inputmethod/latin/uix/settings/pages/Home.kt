package org.futo.inputmethod.latin.uix.settings.pages

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import org.futo.inputmethod.latin.ATLCompat
import org.futo.inputmethod.latin.BuildConfig
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.LocalKeyboardScheme
import org.futo.inputmethod.latin.uix.LocalNavController
import org.futo.inputmethod.latin.uix.SYSTEM_VOICE_INPUT_PACKAGE
import org.futo.inputmethod.latin.uix.THEME_KEY
import org.futo.inputmethod.latin.uix.TextEditPopupActivity
import org.futo.inputmethod.latin.uix.theme.getThemeOption
import org.futo.inputmethod.latin.uix.theme.orDefault
import org.futo.inputmethod.latin.uix.USE_SYSTEM_VOICE_INPUT
import org.futo.inputmethod.latin.uix.settings.NavigationItem
import org.futo.inputmethod.latin.uix.settings.NavigationItemStyle
import org.futo.inputmethod.latin.uix.settings.UserSetting
import org.futo.inputmethod.latin.uix.settings.UserSettingsMenu
import org.futo.inputmethod.latin.uix.settings.render
import org.futo.inputmethod.latin.uix.settings.useDataStoreValue
import org.futo.inputmethod.latin.uix.settings.userSettingDecorationOnly
import org.futo.inputmethod.latin.uix.settings.userSettingNavigationItem
import org.futo.inputmethod.latin.uix.theme.Typography
import org.futo.inputmethod.updates.ConditionalMigrateUpdateNotice
import org.futo.inputmethod.updates.openManualUpdateCheck

val HomeScreenLite = UserSettingsMenu(
    title = R.string.settings_home_title,
    navPath = "home", registerNavPath = false,
    settings = listOf(
        userSettingDecorationOnly {
            val context = LocalContext.current
            if(ATLCompat.IsATL) {
                NavigationItem(
                    title = "Launch keyboard (window)",
                    style = NavigationItemStyle.Misc,
                    navigate = { ATLCompat.launchKeyboard(context, false) }
                )
                NavigationItem(
                    title = "Launch keyboard (layershell)",
                    style = NavigationItemStyle.Misc,
                    navigate = { ATLCompat.launchKeyboard(context, true) }
                )
            }

        },

        userSettingNavigationItem(
            title = R.string.settings_check_for_updates_manually,
            style = NavigationItemStyle.Misc,
            navigate = { nav -> nav.context.openManualUpdateCheck() }
        ),

        userSettingNavigationItem(
            title = R.string.language_settings_title,
            style = NavigationItemStyle.HomePrimary,
            navigateTo = "languages",
            icon = R.drawable.globe
        ),

        userSettingNavigationItem(
            title = R.string.settings_keyboard_typing_title,
            style = NavigationItemStyle.HomeSecondary,
            navigateTo = "keyboardAndTyping",
            icon = R.drawable.keyboard
        ),

        userSettingNavigationItem(
            title = SwipeMenu.title,
            style = NavigationItemStyle.HomePrimary,
            navigateTo = SwipeMenu.navPath,
            icon = R.drawable.swipe_icon
        ),

        userSettingNavigationItem(
            title = R.string.prediction_settings_title,
            style = NavigationItemStyle.HomeTertiary,
            navigateTo = PredictiveTextMenu.navPath,
            icon = R.drawable.text_prediction
        ),

        userSettingNavigationItem(
            title = R.string.action_settings_title,
            style = NavigationItemStyle.HomeSecondary,
            navigateTo = "actions",
            icon = R.drawable.smile
        ),

        userSettingNavigationItem(
            title = R.string.theme_settings_title,
            style = NavigationItemStyle.HomeTertiary,
            navigateTo = "themes",
            icon = R.drawable.themes
        ),
    )
)

@Composable
private fun SettingsGroupSection(
    title: String,
    content: @Composable () -> Unit
) {
    val scheme = LocalKeyboardScheme.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = Typography.Label,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 8.dp)
        )
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(shape)
                .background(scheme.keyboardContainer)
                .border(1.dp, scheme.outlineVariant, shape)
        ) {
            content()
        }
    }
}

@Composable
private fun HeroKeyboardPreviewCard(
    onOpenThemes: () -> Unit,
    onOpenTestBox: () -> Unit
) {
    val context = LocalContext.current
    val scheme = LocalKeyboardScheme.current
    val haptic = LocalHapticFeedback.current
    val cardShape = RoundedCornerShape(18.dp)
    val themeKey = useDataStoreValue(THEME_KEY)
    val activeThemeName = getThemeOption(context, themeKey)?.orDefault(context)?.let {
        if (it.name != 0) stringResource(it.name) else null
    } ?: stringResource(R.string.theme_settings_title)
    val openThemesLabel = stringResource(R.string.settings_home_open_themes)
    val tryTypingLabel = stringResource(R.string.settings_try_typing_here)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(cardShape)
            .background(scheme.keyboardContainer)
            .border(1.dp, scheme.outlineVariant, cardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = openThemesLabel) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenThemes()
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = CenterVertically
        ) {
            Text(
                text = activeThemeName,
                style = Typography.Body.Medium,
                color = scheme.onSurface
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(scheme.primaryTransparent)
                    .border(1.dp, scheme.primary.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.theme_settings_title),
                    style = Typography.Small.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.secondary
                )
            }
        }

        // Miniature tactile keycap preview reflecting active KeyboardColorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.keyboardSurface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = openThemesLabel) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenThemes()
                }
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(10) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(scheme.keyboardContainer)
                            .border(0.75.dp, scheme.outlineVariant, RoundedCornerShape(5.dp))
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(9) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(scheme.keyboardContainer)
                            .border(0.75.dp, scheme.outlineVariant, RoundedCornerShape(5.dp))
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(scheme.keyboardContainerVariant)
                )
                repeat(7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(scheme.keyboardContainer)
                            .border(0.75.dp, scheme.outlineVariant, RoundedCornerShape(5.dp))
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(scheme.keyboardContainerVariant)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1.5f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(scheme.keyboardContainerVariant)
                )
                Box(
                    modifier = Modifier
                        .weight(4.6f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(scheme.keyboardContainer)
                        .border(0.75.dp, scheme.outlineVariant, RoundedCornerShape(5.dp))
                )
                Box(
                    modifier = Modifier
                        .weight(1.6f)
                        .height(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(scheme.primary)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(scheme.keyboardSurface)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = tryTypingLabel) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenTestBox()
                }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_try_typing_here),
                style = Typography.Small,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreen(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val isDeveloper = useDataStoreValue(IS_DEVELOPER)
    val isPaid = useDataStoreValue(IS_ALREADY_PAID)
    val scheme = LocalKeyboardScheme.current
    val haptic = LocalHapticFeedback.current

    val openTestEditor = {
        val intent = Intent()
        intent.setClass(context, TextEditPopupActivity::class.java)
        intent.setFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        context.startActivity(intent)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
    ) {
        Column(
            modifier = Modifier
                .weight(1.0f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = CenterVertically
            ) {
                Text(
                    stringResource(R.string.english_ime_settings),
                    style = Typography.Display.Large,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1.0f)
                )

                Spacer(Modifier.width(8.dp))

                val searchLabel = stringResource(R.string.settings_search_menu_title)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = searchLabel) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            navController.navigate("search")
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(scheme.keyboardContainer)
                            .border(1.dp, scheme.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = searchLabel,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            ConditionalMigrateUpdateNotice()

            HeroKeyboardPreviewCard(
                onOpenThemes = { navController.navigate("themes") },
                onOpenTestBox = openTestEditor
            )

            SettingsGroupSection(title = stringResource(R.string.settings_home_group_script_typing)) {
                NavigationItem(
                    title = stringResource(R.string.language_settings_title),
                    style = NavigationItemStyle.HomePrimary,
                    icon = painterResource(R.drawable.globe),
                    navigate = { navController.navigate("languages") }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(R.string.settings_keyboard_typing_title),
                    style = NavigationItemStyle.HomeSecondary,
                    icon = painterResource(R.drawable.keyboard),
                    navigate = { navController.navigate("keyboardAndTyping") }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(SwipeMenu.title),
                    style = NavigationItemStyle.HomePrimary,
                    icon = painterResource(R.drawable.swipe_icon),
                    navigate = { navController.navigate(SwipeMenu.navPath) }
                )
            }

            SettingsGroupSection(title = stringResource(R.string.settings_home_group_look_lexicon)) {
                NavigationItem(
                    title = stringResource(R.string.theme_settings_title),
                    style = NavigationItemStyle.HomeTertiary,
                    icon = painterResource(R.drawable.themes),
                    navigate = { navController.navigate("themes") }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(R.string.prediction_settings_title),
                    style = NavigationItemStyle.HomeTertiary,
                    icon = painterResource(R.drawable.text_prediction),
                    navigate = { navController.navigate(PredictiveTextMenu.navPath) }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(R.string.action_settings_title),
                    style = NavigationItemStyle.HomeSecondary,
                    icon = painterResource(R.drawable.smile),
                    navigate = { navController.navigate("actions") }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(VoiceInputMenu.title),
                    style = NavigationItemStyle.HomePrimary,
                    icon = painterResource(R.drawable.mic_fill),
                    navigate = { navController.navigate(VoiceInputMenu.navPath) }
                )
            }

            SettingsGroupSection(title = stringResource(R.string.settings_home_group_system_help)) {
                NavigationItem(
                    title = stringResource(R.string.settings_check_for_updates_manually),
                    style = NavigationItemStyle.Misc,
                    navigate = { context.openManualUpdateCheck() }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(HelpMenu.title),
                    style = NavigationItemStyle.Misc,
                    navigate = { navController.navigate(HelpMenu.navPath) }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(MiscMenu.title),
                    style = NavigationItemStyle.Misc,
                    navigate = { navController.navigate(MiscMenu.navPath) }
                )
                HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                NavigationItem(
                    title = stringResource(R.string.credits_menu_title),
                    style = NavigationItemStyle.Misc,
                    navigate = { navController.navigate("credits") }
                )
                if (isDeveloper || LocalInspectionMode.current) {
                    HorizontalDivider(thickness = 1.dp, color = scheme.outlineVariant)
                    NavigationItem(
                        title = stringResource(R.string.dev_settings_title),
                        style = NavigationItemStyle.Misc,
                        navigate = { navController.navigate("developer") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if(isPaid || LocalInspectionMode.current) {
                Text(
                    stringResource(R.string.payment_paid_version_indicator),
                    style = Typography.SmallMl,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Text(
                "v${BuildConfig.VERSION_NAME}",
                style = Typography.Small,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}