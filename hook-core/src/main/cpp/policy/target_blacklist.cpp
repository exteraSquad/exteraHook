/*
 * This is the source code of exteraHook.
 *
 * We do not and cannot prevent the use of our code,
 * but be respectful and credit the original author.
 *
 * Copyright (c) exteraHook, 2026
 *
 * Licensed under the GNU LGPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

#include "policy/target_blacklist.h"

#include <cstddef>

namespace exterahook::policy {
namespace {

constexpr std::string_view kBlacklistedPrefixes[] = {
        "de.robv.android.xposed",
        "com.exteragram.hook.",
        "com.exteragram.messenger.api",
        "com.exteragram.messenger.badges",
        "com.exteragram.messenger.plugins.analyzer",
        "com.exteragram.messenger.plugins.catalog",
        "com.exteragram.messenger.plugins.ui.components.InstallPluginBottomSheet",
        "com.exteragram.messenger.plugins.ui.components.UnknownSourcesBottomSheet",
        "com.exteragram.messenger.plugins.ui.components.SafeModeBottomSheet",
        "com.exteragram.messenger.plugins.ui.components.PluginAnalysis",
        "com.exteragram.messenger.plugins.ui.components.AnalysisSummaryCell",
        "com.exteragram.messenger.plugins.ui.components.AnalysisStatementCell",
        "com.exteragram.messenger.security",
        "org.telegram.ui.Cells.UnconfirmedAuthHintCell",
        "org.telegram.ui.Wallet.GramWallet",
        "org.telegram.ui.Wallet.WalletEngine2",
        "org.telegram.ui.Wallet.PasswordRequest",
        "org.telegram.ui.Wallet.WalletSecretPhraseFragment",
        "org.telegram.ui.Wallet.WalletKeysBackupFragment",
        "org.telegram.ui.Wallet.WalletImportFragment",
        "org.telegram.ui.Wallet.WalletTestPhraseFragment",
        "org.telegram.ui.Wallet.WalletWordCell",
        "org.telegram.ui.Wallet.WalletSendEnterAmount",
        "android.hardware.input.IInputManager$Stub$Proxy",
        "android.view.accessibility.IAccessibilityManager$Stub$Proxy",
        "android.view.VerifiedInputEvent",
        "android.view.VerifiedMotionEvent",
        "android.view.VerifiedKeyEvent",
};

constexpr std::string_view kBlacklistedMembers[] = {
        "com.exteragram.messenger.ExteraConfig#getPluginsEngine",
        "com.exteragram.messenger.ExteraConfig#setPluginsEngine",
        "com.exteragram.messenger.ExteraConfig#getPluginsSafeMode",
        "com.exteragram.messenger.ExteraConfig#setPluginsSafeMode",
        "com.exteragram.messenger.ExteraConfig#getPluginsUnknownSources",
        "com.exteragram.messenger.ExteraConfig#setPluginsUnknownSources",
        "com.exteragram.messenger.ExteraConfig#getPluginsStaticAnalysis",
        "com.exteragram.messenger.ExteraConfig#setPluginsStaticAnalysis",
        "com.exteragram.messenger.ExteraConfig#getPluginsDevMode",
        "com.exteragram.messenger.ExteraConfig#setPluginsDevMode",
        "android.hardware.input.InputManager#verifyInputEvent",
        "android.hardware.input.InputManagerGlobal#verifyInputEvent",
        "android.view.accessibility.AccessibilityManager#getEnabledAccessibilityServiceList",
        "android.view.accessibility.AccessibilityManager#isTouchExplorationEnabled",
        "android.os.BinderProxy#transact",
        "android.os.BinderProxy#transactNative",
};

}

bool IsTargetBlacklisted(std::string_view class_name, std::string_view member_name) {
    for (const std::string_view prefix : kBlacklistedPrefixes) {
        if (class_name.starts_with(prefix)) {
            return true;
        }
    }
    for (const std::string_view member : kBlacklistedMembers) {
        const std::size_t separator = member.find('#');
        if (class_name == member.substr(0, separator) && member_name == member.substr(separator + 1)) {
            return true;
        }
    }
    return false;
}

}
