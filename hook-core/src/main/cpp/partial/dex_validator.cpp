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

#include "partial/dex_validator.h"

#include <cstring>

#include "slicer/dex_bytecode.h"
#include "slicer/dex_format.h"

namespace exterahook::partial {

namespace {

constexpr uint32_t kHeaderSize = 0x70;
constexpr uint32_t kEndianTag = 0x12345678;
constexpr uint32_t kNoIndex = 0xffffffff;
constexpr uint16_t kPackedSwitchIdent = 0x0100;
constexpr uint16_t kSparseSwitchIdent = 0x0200;
constexpr uint16_t kFillArrayDataIdent = 0x0300;

uint32_t Adler32(const uint8_t *data, size_t size) {
    constexpr uint32_t kBase = 65521;
    constexpr size_t kChunk = 5552;
    uint32_t a = 1;
    uint32_t b = 0;
    while (size > 0) {
        size_t chunk = size < kChunk ? size : kChunk;
        size -= chunk;
        while (chunk >= 8) {
            a += data[0]; b += a;
            a += data[1]; b += a;
            a += data[2]; b += a;
            a += data[3]; b += a;
            a += data[4]; b += a;
            a += data[5]; b += a;
            a += data[6]; b += a;
            a += data[7]; b += a;
            data += 8;
            chunk -= 8;
        }
        while (chunk-- > 0) {
            a += *data++;
            b += a;
        }
        a %= kBase;
        b %= kBase;
    }
    return (b << 16) | a;
}

template <typename T>
T Load(const uint8_t *image, uint64_t offset) {
    T value;
    std::memcpy(&value, image + offset, sizeof(T));
    return value;
}

bool SectionFits(uint32_t offset, uint32_t count, uint32_t element, uint32_t file_size) {
    if (count == 0) {
        return true;
    }
    if (offset < kHeaderSize || offset % 4 != 0) {
        return false;
    }
    return static_cast<uint64_t>(offset) + static_cast<uint64_t>(count) * element <= file_size;
}

const dex::Header &HeaderOf(const uint8_t *image) {
    return *reinterpret_cast<const dex::Header *>(image);
}

struct LebReader {
    const uint8_t *ptr;
    const uint8_t *end;
    bool ok = true;

    uint32_t Unsigned() {
        uint32_t result = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            if (ptr >= end) {
                ok = false;
                return 0;
            }
            const uint8_t byte = *ptr++;
            result |= static_cast<uint32_t>(byte & 0x7f) << shift;
            if ((byte & 0x80) == 0) {
                return result;
            }
        }
        ok = false;
        return 0;
    }

    int32_t Signed() {
        uint32_t result = 0;
        int shift = 0;
        uint8_t byte = 0;
        do {
            if (ptr >= end || shift >= 35) {
                ok = false;
                return 0;
            }
            byte = *ptr++;
            result |= static_cast<uint32_t>(byte & 0x7f) << shift;
            shift += 7;
        } while ((byte & 0x80) != 0);
        if (shift < 32 && (byte & 0x40) != 0) {
            result |= ~0u << shift;
        }
        return static_cast<int32_t>(result);
    }
};

int32_t Wide(const uint16_t *units) {
    return static_cast<int32_t>(static_cast<uint32_t>(units[0]) | (static_cast<uint32_t>(units[1]) << 16));
}

bool PayloadLength(const uint16_t *insns, size_t count, size_t pc, size_t *length) {
    if (pc + 2 > count) {
        return false;
    }
    const uint64_t size = insns[pc + 1];
    uint64_t units = 0;
    switch (insns[pc]) {
        case kPackedSwitchIdent:
            units = 4 + size * 2;
            break;
        case kSparseSwitchIdent:
            units = 2 + size * 4;
            break;
        case kFillArrayDataIdent: {
            if (pc + 4 > count) {
                return false;
            }
            const uint64_t elements = static_cast<uint32_t>(Wide(insns + pc + 2));
            units = 4 + (elements * size + 1) / 2;
            break;
        }
        default:
            return false;
    }
    if (pc + units > count) {
        return false;
    }
    *length = static_cast<size_t>(units);
    return true;
}

bool InCode(int64_t target, size_t count) {
    return target >= 0 && static_cast<uint64_t>(target) < count;
}

std::string ValidatePayload(const uint16_t *insns, size_t count, size_t pc, int64_t target, dex::Opcode opcode) {
    if (!InCode(target, count)) {
        return "payload outside the method";
    }
    const auto at = static_cast<size_t>(target);
    const uint16_t expected = opcode == dex::OP_PACKED_SWITCH ? kPackedSwitchIdent
                              : opcode == dex::OP_SPARSE_SWITCH ? kSparseSwitchIdent
                                                                : kFillArrayDataIdent;
    size_t length = 0;
    if (insns[at] != expected || !PayloadLength(insns, count, at, &length)) {
        return "malformed payload";
    }
    if (expected == kFillArrayDataIdent) {
        return {};
    }
    const size_t entries = insns[at + 1];
    const uint16_t *targets = expected == kPackedSwitchIdent ? insns + at + 4 : insns + at + 2 + entries * 2;
    for (size_t i = 0; i < entries; i++) {
        if (!InCode(static_cast<int64_t>(pc) + Wide(targets + i * 2), count)) {
            return "switch target outside the method";
        }
    }
    return {};
}

bool IsDecodedFormat(dex::InstructionFormat format) {
    switch (format) {
        case dex::k10x:
        case dex::k12x:
        case dex::k22x:
        case dex::k32x:
        case dex::k11n:
        case dex::k21s:
        case dex::k31i:
        case dex::k11x:
        case dex::k10t:
        case dex::k20t:
        case dex::k30t:
        case dex::k21t:
        case dex::k31t:
        case dex::k23x:
        case dex::k22t:
        case dex::k22b:
        case dex::k22s:
        case dex::k22c:
        case dex::k21c:
        case dex::k31c:
        case dex::k35c:
        case dex::k3rc:
        case dex::k21h:
        case dex::k51l:
            return true;
        default:
            return false;
    }
}

std::string ValidateIndex(const dex::Header &header, dex::Opcode opcode, const dex::Instruction &instruction,
                          dex::InstructionFormat format) {
    const dex::InstructionIndexType type = dex::GetIndexTypeFromOpcode(opcode);
    if (type == dex::kIndexNone) {
        return {};
    }
    const uint32_t index = format == dex::k22c ? instruction.vC : instruction.vB;
    uint32_t limit = 0;
    switch (type) {
        case dex::kIndexStringRef:
            limit = header.string_ids_size;
            break;
        case dex::kIndexTypeRef:
            limit = header.type_ids_size;
            break;
        case dex::kIndexFieldRef:
            limit = header.field_ids_size;
            break;
        case dex::kIndexMethodRef:
            limit = header.method_ids_size;
            break;
        default:
            return std::string("unsupported instruction ") + dex::GetOpcodeName(opcode);
    }
    return index < limit ? std::string() : std::string("index out of range in ") + dex::GetOpcodeName(opcode);
}

std::string ValidateInstructions(const dex::Header &header, const uint16_t *insns, size_t count) {
    size_t pc = 0;
    while (pc < count) {
        const uint16_t unit = insns[pc];
        if (unit == kPackedSwitchIdent || unit == kSparseSwitchIdent || unit == kFillArrayDataIdent) {
            size_t length = 0;
            if (!PayloadLength(insns, count, pc, &length)) {
                return "malformed payload";
            }
            pc += length;
            continue;
        }
        const dex::Opcode opcode = dex::OpcodeFromBytecode(unit);
        if ((dex::GetVerifyFlagsFromOpcode(opcode) & dex::kVerifyError) != 0) {
            return "invalid opcode";
        }
        const dex::InstructionFormat format = dex::GetFormatFromOpcode(opcode);
        if (!IsDecodedFormat(format)) {
            return std::string("unsupported instruction ") + dex::GetOpcodeName(opcode);
        }
        const size_t width = dex::GetWidthFromFormat(format);
        if (width == 0 || pc + width > count) {
            return "truncated instruction";
        }
        const uint16_t *at = insns + pc;
        if (auto error = ValidateIndex(header, opcode, dex::DecodeInstruction(at), format); !error.empty()) {
            return error;
        }
        int64_t target = -1;
        bool branch = true;
        switch (format) {
            case dex::k10t:
                target = static_cast<int64_t>(pc) + static_cast<int8_t>(unit >> 8);
                break;
            case dex::k20t:
            case dex::k21t:
            case dex::k22t:
                target = static_cast<int64_t>(pc) + static_cast<int16_t>(at[1]);
                break;
            case dex::k30t:
            case dex::k31t:
                target = static_cast<int64_t>(pc) + Wide(at + 1);
                break;
            default:
                branch = false;
        }
        if (branch) {
            if (format == dex::k31t) {
                if (auto error = ValidatePayload(insns, count, pc, target, opcode); !error.empty()) {
                    return error;
                }
            } else if (!InCode(target, count)) {
                return "branch outside the method";
            }
        }
        pc += width;
    }
    return {};
}

std::string ValidateTries(const dex::Header &header, const ir::Code *code) {
    const size_t count = code->instructions.size();
    const auto *handlers = code->catch_handlers.ptr<uint8_t>();
    const size_t handlers_size = code->try_blocks.empty() ? 0 : code->catch_handlers.size();
    for (const auto &block : code->try_blocks) {
        if (static_cast<uint64_t>(block.start_addr) + block.insn_count > count) {
            return "try block outside the method";
        }
        if (block.handler_off >= handlers_size) {
            return "catch handler outside the method";
        }
        LebReader reader{handlers + block.handler_off, handlers + handlers_size};
        const int32_t catches = reader.Signed();
        if (!reader.ok || catches < -65536 || catches > 65536) {
            return "malformed catch handler";
        }
        const int32_t typed = catches < 0 ? -catches : catches;
        for (int32_t i = 0; i < typed; i++) {
            const uint32_t type = reader.Unsigned();
            const uint32_t address = reader.Unsigned();
            if (!reader.ok || type >= header.type_ids_size || address >= count) {
                return "malformed catch handler";
            }
        }
        if (catches <= 0) {
            const uint32_t address = reader.Unsigned();
            if (!reader.ok || address >= count) {
                return "malformed catch-all handler";
            }
        }
    }
    return {};
}

std::string ValidateDebugInfo(const dex::Header &header, const ir::Code *code) {
    const ir::DebugInfo *info = code->debug_info;
    if (info == nullptr || info->data.size() == 0) {
        return {};
    }
    const auto *data = info->data.ptr<uint8_t>();
    LebReader reader{data, data + info->data.size()};
    auto string_or_none = [&](uint32_t value) { return value == 0 || value - 1 < header.string_ids_size; };
    auto type_or_none = [&](uint32_t value) { return value == 0 || value - 1 < header.type_ids_size; };
    while (reader.ok && reader.ptr < reader.end) {
        const uint8_t opcode = *reader.ptr++;
        switch (opcode) {
            case dex::DBG_END_SEQUENCE:
                return {};
            case dex::DBG_ADVANCE_PC:
            case dex::DBG_END_LOCAL:
            case dex::DBG_RESTART_LOCAL:
                reader.Unsigned();
                break;
            case dex::DBG_ADVANCE_LINE:
                reader.Signed();
                break;
            case dex::DBG_START_LOCAL:
                reader.Unsigned();
                if (!string_or_none(reader.Unsigned()) || !type_or_none(reader.Unsigned())) {
                    return "malformed debug info";
                }
                break;
            case dex::DBG_START_LOCAL_EXTENDED:
                reader.Unsigned();
                if (!string_or_none(reader.Unsigned()) || !type_or_none(reader.Unsigned()) ||
                    !string_or_none(reader.Unsigned())) {
                    return "malformed debug info";
                }
                break;
            case dex::DBG_SET_FILE:
                if (!string_or_none(reader.Unsigned())) {
                    return "malformed debug info";
                }
                break;
            default:
                break;
        }
    }
    return "malformed debug info";
}

}

std::string ValidateStructure(const uint8_t *image, size_t size) {
    if (image == nullptr || size < kHeaderSize) {
        return "dex image is too small";
    }
    if (std::memcmp(image, "dex\n", 4) != 0 || image[7] != 0) {
        return "not a standard dex image";
    }
    const int version = (image[4] - '0') * 100 + (image[5] - '0') * 10 + (image[6] - '0');
    if (version < 35 || version > 39) {
        return "unsupported dex version " + std::string(reinterpret_cast<const char *>(image + 4), 3);
    }
    const dex::Header &header = HeaderOf(image);
    const uint32_t file_size = header.file_size;
    if (file_size < kHeaderSize || file_size > size || header.header_size != kHeaderSize ||
        header.endian_tag != kEndianTag) {
        return "malformed dex header";
    }
    if (!SectionFits(header.string_ids_off, header.string_ids_size, 4, file_size) ||
        !SectionFits(header.type_ids_off, header.type_ids_size, 4, file_size) ||
        !SectionFits(header.proto_ids_off, header.proto_ids_size, 12, file_size) ||
        !SectionFits(header.field_ids_off, header.field_ids_size, 8, file_size) ||
        !SectionFits(header.method_ids_off, header.method_ids_size, 8, file_size) ||
        !SectionFits(header.class_defs_off, header.class_defs_size, 32, file_size) ||
        static_cast<uint64_t>(header.data_off) + header.data_size > file_size ||
        header.type_ids_size > 65536 || header.proto_ids_size > 65536) {
        return "dex section outside the image";
    }
    if (header.map_off < kHeaderSize || header.map_off % 4 != 0 || static_cast<uint64_t>(header.map_off) + 4 > file_size ||
        static_cast<uint64_t>(header.map_off) + 4 + static_cast<uint64_t>(Load<uint32_t>(image, header.map_off)) * 12 >
        file_size) {
        return "dex map outside the image";
    }
    for (uint32_t i = 0; i < header.string_ids_size; i++) {
        if (Load<uint32_t>(image, header.string_ids_off + 4ull * i) >= file_size) {
            return "string data outside the image";
        }
    }
    for (uint32_t i = 0; i < header.type_ids_size; i++) {
        if (Load<uint32_t>(image, header.type_ids_off + 4ull * i) >= header.string_ids_size) {
            return "type descriptor out of range";
        }
    }
    for (uint32_t i = 0; i < header.proto_ids_size; i++) {
        const uint64_t at = header.proto_ids_off + 12ull * i;
        if (Load<uint32_t>(image, at) >= header.string_ids_size ||
            Load<uint32_t>(image, at + 4) >= header.type_ids_size ||
            Load<uint32_t>(image, at + 8) >= file_size) {
            return "prototype out of range";
        }
    }
    for (uint32_t i = 0; i < header.field_ids_size; i++) {
        const uint64_t at = header.field_ids_off + 8ull * i;
        if (Load<uint16_t>(image, at) >= header.type_ids_size || Load<uint16_t>(image, at + 2) >= header.type_ids_size ||
            Load<uint32_t>(image, at + 4) >= header.string_ids_size) {
            return "field reference out of range";
        }
    }
    for (uint32_t i = 0; i < header.method_ids_size; i++) {
        const uint64_t at = header.method_ids_off + 8ull * i;
        if (Load<uint16_t>(image, at) >= header.type_ids_size || Load<uint16_t>(image, at + 2) >= header.proto_ids_size ||
            Load<uint32_t>(image, at + 4) >= header.string_ids_size) {
            return "method reference out of range";
        }
    }
    for (uint32_t i = 0; i < header.class_defs_size; i++) {
        const uint64_t at = header.class_defs_off + 32ull * i;
        const uint32_t super_class = Load<uint32_t>(image, at + 8);
        if (Load<uint32_t>(image, at) >= header.type_ids_size ||
            (super_class != kNoIndex && super_class >= header.type_ids_size) ||
            Load<uint32_t>(image, at + 12) >= file_size || Load<uint32_t>(image, at + 20) >= file_size ||
            Load<uint32_t>(image, at + 24) >= file_size || Load<uint32_t>(image, at + 28) >= file_size) {
            return "class definition out of range";
        }
    }
    return {};
}

std::string ValidateImage(const uint8_t *image, size_t size) {
    if (auto error = ValidateStructure(image, size); !error.empty()) {
        return error;
    }
    const dex::Header &header = HeaderOf(image);
    if (Adler32(image + 12, header.file_size - 12) != header.checksum) {
        return "dex checksum mismatch";
    }
    return {};
}

std::string ValidateCode(const uint8_t *image, const ir::Code *code) {
    if (code == nullptr) {
        return "method has no code";
    }
    const dex::Header &header = HeaderOf(image);
    if (auto error = ValidateInstructions(header, code->instructions.data(), code->instructions.size());
        !error.empty()) {
        return error;
    }
    if (auto error = ValidateTries(header, code); !error.empty()) {
        return error;
    }
    return ValidateDebugInfo(header, code);
}

}
