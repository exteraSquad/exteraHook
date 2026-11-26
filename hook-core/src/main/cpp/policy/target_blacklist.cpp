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

#include <array>
#include <cstddef>
#include <cstdint>

#include "policy/obfuscated_literal.h"

namespace exterahook::policy {
namespace {

struct SealedEntry {
    std::size_t length;
    std::uint64_t hash;
};

std::uint64_t Salt() noexcept {
    return DeriveAddressSalt(&Salt, &IsTargetBlacklisted);
}

std::uint64_t Seal(std::uint64_t hash, std::uint64_t salt) noexcept {
    const auto rotation = static_cast<unsigned int>((salt >> 59u) & 31u) + 1u;
    return RotateLeft(hash ^ salt ^ 0xA5A5F0F00F0F5A5Aull, rotation);
}

template <typename... Literals>
std::array<SealedEntry, sizeof...(Literals)> SealAll(const Literals &...literals) noexcept {
    const auto salt = Salt();
    return {SealedEntry{literals.size(), Seal(literals.Hash(), salt)}...};
}

template <std::size_t N>
consteval auto Entry(const char (&value)[N]) noexcept {
    return Obfuscate<0x67, 17>(value);
}

const auto &BlacklistedPrefixes() {
    static const auto prefixes = SealAll(
            Entry("de.robv.android.xposed"),
            Entry("com.exteragram.hook."),
            Entry("com.exteragram.messenger.api"),
            Entry("com.exteragram.messenger.badges"),
            Entry("com.exteragram.messenger.plugins.analyzer"),
            Entry("com.exteragram.messenger.plugins.catalog"),
            Entry("com.exteragram.messenger.plugins.ui.components.InstallPluginBottomSheet"),
            Entry("com.exteragram.messenger.plugins.ui.components.UnknownSourcesBottomSheet"),
            Entry("com.exteragram.messenger.plugins.ui.components.SafeModeBottomSheet"),
            Entry("com.exteragram.messenger.plugins.ui.components.PluginAnalysis"),
            Entry("com.exteragram.messenger.plugins.ui.components.AnalysisSummaryCell"),
            Entry("com.exteragram.messenger.plugins.ui.components.AnalysisStatementCell"),
            Entry("com.exteragram.messenger.security"),
            Entry("org.telegram.ui.Cells.UnconfirmedAuthHintCell"),
            Entry("org.telegram.ui.Wallet.GramWallet"),
            Entry("org.telegram.ui.Wallet.WalletEngine2"),
            Entry("org.telegram.ui.Wallet.PasswordRequest"),
            Entry("org.telegram.ui.Wallet.WalletSecretPhraseFragment"),
            Entry("org.telegram.ui.Wallet.WalletKeysBackupFragment"),
            Entry("org.telegram.ui.Wallet.WalletImportFragment"),
            Entry("org.telegram.ui.Wallet.WalletTestPhraseFragment"),
            Entry("org.telegram.ui.Wallet.WalletWordCell"),
            Entry("org.telegram.ui.Wallet.WalletSendEnterAmount"),
            Entry("android.hardware.input.IInputManager$Stub$Proxy"),
            Entry("android.view.accessibility.IAccessibilityManager$Stub$Proxy"),
            Entry("android.view.VerifiedInputEvent"),
            Entry("android.view.VerifiedMotionEvent"),
            Entry("android.view.VerifiedKeyEvent")
    );
    return prefixes;
}

const auto &BlacklistedMembers() {
    static const auto members = SealAll(
            Entry("com.exteragram.messenger.ExteraConfig#getPluginsEngine"),
            Entry("com.exteragram.messenger.ExteraConfig#setPluginsEngine"),
            Entry("com.exteragram.messenger.ExteraConfig#getPluginsSafeMode"),
            Entry("com.exteragram.messenger.ExteraConfig#setPluginsSafeMode"),
            Entry("com.exteragram.messenger.ExteraConfig#getPluginsUnknownSources"),
            Entry("com.exteragram.messenger.ExteraConfig#setPluginsUnknownSources"),
            Entry("com.exteragram.messenger.ExteraConfig#getPluginsStaticAnalysis"),
            Entry("com.exteragram.messenger.ExteraConfig#setPluginsStaticAnalysis"),
            Entry("com.exteragram.messenger.ExteraConfig#getPluginsDevMode"),
            Entry("com.exteragram.messenger.ExteraConfig#setPluginsDevMode"),
            Entry("android.hardware.input.InputManager#verifyInputEvent"),
            Entry("android.hardware.input.InputManagerGlobal#verifyInputEvent"),
            Entry("android.view.accessibility.AccessibilityManager#getEnabledAccessibilityServiceList"),
            Entry("android.view.accessibility.AccessibilityManager#isTouchExplorationEnabled"),
            Entry("android.os.BinderProxy#transact"),
            Entry("android.os.BinderProxy#transactNative")
    );
    return members;
}

template <typename Entries>
bool Contains(const Entries &entries, std::size_t length, std::uint64_t hash) {
    for (const auto &entry : entries) {
        if (entry.length == length && entry.hash == hash) {
            return true;
        }
    }
    return false;
}

}

bool IsTargetBlacklisted(std::string_view class_name, std::string_view member_name) {
    const auto salt = Salt();
    std::uint64_t rolling = kFnv1aOffsetBasis;
    for (std::size_t i = 0; i < class_name.size(); ++i) {
        rolling = ExtendHash(rolling, class_name[i]);
        if (Contains(BlacklistedPrefixes(), i + 1, Seal(rolling, salt))) {
            return true;
        }
    }

    rolling = ExtendHash(rolling, '#');
    for (const char ch : member_name) {
        rolling = ExtendHash(rolling, ch);
    }
    return Contains(BlacklistedMembers(), class_name.size() + 1 + member_name.size(), Seal(rolling, salt));
}

}
