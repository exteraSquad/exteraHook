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

#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <string>
#include <string_view>

namespace exterahook::policy {

inline constexpr std::uint64_t kFnv1aOffsetBasis = 14695981039346656037ull;
inline constexpr std::uint64_t kFnv1aPrime = 1099511628211ull;

constexpr std::uint64_t ExtendHash(std::uint64_t hash, char value) noexcept {
    hash ^= static_cast<unsigned char>(value);
    hash *= kFnv1aPrime;
    return hash;
}

constexpr std::uint64_t RotateLeft(std::uint64_t value, unsigned int bits) noexcept {
    return (value << bits) | (value >> (64u - bits));
}

constexpr std::uint64_t HashString(std::string_view value) noexcept {
    std::uint64_t hash = kFnv1aOffsetBasis;
    for (const char ch : value) {
        hash = ExtendHash(hash, ch);
    }
    return hash;
}

template <std::uint8_t Key, unsigned Step, std::size_t Size>
struct ObfuscatedLiteral {
    std::array<std::uint8_t, Size> bytes;

    static constexpr std::uint8_t Mask(std::size_t index) noexcept {
        return static_cast<std::uint8_t>(Key + index * Step);
    }

    constexpr char At(std::size_t index) const noexcept {
        return static_cast<char>(bytes[index] ^ Mask(index));
    }

    constexpr std::size_t size() const noexcept { return Size; }

    std::string Decode() const {
        std::string decoded;
        decoded.reserve(Size);
        for (std::size_t i = 0; i < Size; ++i) {
            decoded.push_back(At(i));
        }
        return decoded;
    }

    constexpr std::uint64_t Hash() const noexcept {
        std::uint64_t hash = kFnv1aOffsetBasis;
        for (std::size_t i = 0; i < Size; ++i) {
            hash = ExtendHash(hash, At(i));
        }
        return hash;
    }
};

template <std::uint8_t Key, unsigned Step, std::size_t N>
consteval ObfuscatedLiteral<Key, Step, N - 1> Obfuscate(const char (&value)[N]) noexcept {
    ObfuscatedLiteral<Key, Step, N - 1> literal{};
    for (std::size_t i = 0; i < N - 1; ++i) {
        literal.bytes[i] = static_cast<std::uint8_t>(
                static_cast<unsigned char>(value[i]) ^ ObfuscatedLiteral<Key, Step, N - 1>::Mask(i));
    }
    return literal;
}

template <typename... Anchors>
std::uint64_t DeriveAddressSalt(Anchors... anchors) noexcept {
    const std::uint64_t addresses[] = {static_cast<std::uint64_t>(reinterpret_cast<std::uintptr_t>(anchors))...};
    std::uint64_t salt = kFnv1aOffsetBasis;
    for (unsigned int shift = 0; shift < 64u; shift += 8u) {
        for (const std::uint64_t address : addresses) {
            salt = ExtendHash(salt, static_cast<char>((address >> shift) & 0xFFu));
        }
    }
    return salt;
}

}
