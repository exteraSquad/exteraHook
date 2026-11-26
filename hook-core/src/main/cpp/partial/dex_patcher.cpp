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

#include "partial/dex_patcher.h"
#include "partial/dex_validator.h"

#include <algorithm>
#include <cstdlib>
#include <cstring>
#include <map>
#include <memory>
#include <set>
#include <tuple>

#include "slicer/code_ir.h"
#include "slicer/dex_format.h"
#include "slicer/dex_ir.h"
#include "slicer/dex_ir_builder.h"
#include "slicer/instrumentation.h"
#include "slicer/reader.h"
#include "slicer/writer.h"

namespace exterahook::partial {

namespace {

constexpr const char *kObjectDescriptor = "Ljava/lang/Object;";
constexpr const char *kObjectArrayDescriptor = "[Ljava/lang/Object;";
constexpr const char *kDispatchDescriptor = "Lcom/exteragram/hook/partial/PartialDispatch;";
constexpr const char *kDispatchCall = "call";
constexpr const char *kDispatchAccess = "access";
constexpr const char *kBodyName = "body";
constexpr const char *kOriginalName = "orig";
constexpr const char *kTwinName = "twin";
constexpr const char *kInitKind = "init";
constexpr const char *kNewKind = "new";
constexpr const char *kInitName = "<init>";
constexpr const char *kInvokerDescriptor = "Lcom/exteragram/hook/partial/PartialInvoker;";
constexpr const char *kInvokeName = "invoke";
constexpr dex::u4 kBridgeLocals = 6;

struct BoxInfo {
    const char *box;
    const char *unbox;
};

const BoxInfo *BoxFor(char shorty) {
    static const std::map<char, BoxInfo> boxes = {
            {'Z', {"Ljava/lang/Boolean;", "booleanValue"}},
            {'B', {"Ljava/lang/Byte;", "byteValue"}},
            {'C', {"Ljava/lang/Character;", "charValue"}},
            {'S', {"Ljava/lang/Short;", "shortValue"}},
            {'I', {"Ljava/lang/Integer;", "intValue"}},
            {'J', {"Ljava/lang/Long;", "longValue"}},
            {'F', {"Ljava/lang/Float;", "floatValue"}},
            {'D', {"Ljava/lang/Double;", "doubleValue"}},
    };
    auto it = boxes.find(shorty);
    return it == boxes.end() ? nullptr : &it->second;
}

const char *InvokeKind(dex::Opcode opcode) {
    switch (opcode) {
        case dex::OP_INVOKE_VIRTUAL:
        case dex::OP_INVOKE_VIRTUAL_RANGE:
            return "virtual";
        case dex::OP_INVOKE_SUPER:
        case dex::OP_INVOKE_SUPER_RANGE:
            return "super";
        case dex::OP_INVOKE_DIRECT:
        case dex::OP_INVOKE_DIRECT_RANGE:
            return "direct";
        case dex::OP_INVOKE_STATIC:
        case dex::OP_INVOKE_STATIC_RANGE:
            return "static";
        case dex::OP_INVOKE_INTERFACE:
        case dex::OP_INVOKE_INTERFACE_RANGE:
            return "interface";
        default:
            return nullptr;
    }
}

const char *FieldKind(dex::Opcode opcode) {
    if (opcode >= dex::OP_IGET && opcode <= dex::OP_IGET_SHORT) {
        return "iget";
    }
    if (opcode >= dex::OP_IPUT && opcode <= dex::OP_IPUT_SHORT) {
        return "iput";
    }
    if (opcode >= dex::OP_SGET && opcode <= dex::OP_SGET_SHORT) {
        return "sget";
    }
    if (opcode >= dex::OP_SPUT && opcode <= dex::OP_SPUT_SHORT) {
        return "sput";
    }
    return nullptr;
}

bool IsRange(dex::Opcode opcode) {
    return dex::GetFormatFromOpcode(opcode) == dex::k3rc;
}

class RefCollector : public lir::Visitor {
public:
    std::vector<MemberRef> refs;
    const std::set<lir::Bytecode *> *delegations = nullptr;

    bool Visit(lir::Bytecode *bytecode) override {
        opcode_ = bytecode->opcode;
        delegation_ = delegations != nullptr && delegations->count(bytecode) != 0;
        for (auto *operand : bytecode->operands) {
            operand->Accept(this);
        }
        return true;
    }

    bool Visit(lir::TryBlockEnd *try_end) override {
        for (const auto &handler : try_end->handlers) {
            AddType(handler.ir_type);
        }
        return true;
    }

    bool Visit(lir::Method *method) override {
        const char *kind = delegation_ ? kInitKind : InvokeKind(opcode_);
        if (kind == nullptr) {
            return true;
        }
        Add({'M', kind, method->ir_method->parent->descriptor->c_str(), method->ir_method->name->c_str(),
             method->ir_method->prototype->Signature()});
        return true;
    }

    bool Visit(lir::Field *field) override {
        const char *kind = FieldKind(opcode_);
        if (kind == nullptr) {
            return true;
        }
        Add({'F', kind, field->ir_field->parent->descriptor->c_str(), field->ir_field->name->c_str(),
             field->ir_field->type->descriptor->c_str()});
        return true;
    }

    bool Visit(lir::Type *type) override {
        AddType(type->ir_type);
        return true;
    }

private:
    void AddType(ir::Type *type) {
        const char *descriptor = type->descriptor->c_str();
        while (*descriptor == '[') {
            descriptor++;
        }
        if (*descriptor != 'L') {
            return;
        }
        Add({'T', "type", descriptor, "", ""});
    }

    void Add(MemberRef ref) {
        auto key = std::make_tuple(ref.kind, ref.op, ref.owner, ref.name, ref.signature);
        if (seen_.insert(key).second) {
            refs.push_back(std::move(ref));
        }
    }

    dex::Opcode opcode_ = dex::OP_NOP;
    bool delegation_ = false;
    std::set<std::tuple<char, std::string, std::string, std::string, std::string>> seen_;
};

class BytecodeCollector : public lir::Visitor {
public:
    std::vector<lir::Bytecode *> bytecodes;
    lir::DbgInfoHeader *debug_header = nullptr;

    bool Visit(lir::Bytecode *bytecode) override {
        bytecodes.push_back(bytecode);
        return true;
    }

    bool Visit(lir::DbgInfoHeader *header) override {
        debug_header = header;
        return true;
    }
};

class RegisterReader : public lir::Visitor {
public:
    dex::u4 reg = 0;

    bool Visit(lir::VReg *vreg) override {
        reg = vreg->reg;
        return true;
    }

    bool Visit(lir::VRegPair *pair) override {
        reg = pair->base_reg;
        return true;
    }
};

class RegisterListReader : public lir::Visitor {
public:
    std::vector<dex::u4> regs;

    bool Visit(lir::VRegList *list) override {
        regs = list->registers;
        return true;
    }

    bool Visit(lir::VRegRange *range) override {
        for (int i = 0; i < range->count; i++) {
            regs.push_back(range->base_reg + i);
        }
        return true;
    }
};

std::vector<dex::u4> RegistersOf(lir::Operand *operand) {
    RegisterListReader reader;
    operand->Accept(&reader);
    return reader.regs;
}

std::string FromHex(const std::string &hex) {
    std::string out;
    for (size_t i = 0; i + 1 < hex.size(); i += 2) {
        out.push_back(static_cast<char>(std::stoi(hex.substr(i, 2), nullptr, 16)));
    }
    return out;
}

dex::Opcode MoveFor(ir::Type *type) {
    switch (type->GetCategory()) {
        case ir::Type::Category::Reference:
            return dex::OP_MOVE_OBJECT_16;
        case ir::Type::Category::WideScalar:
            return dex::OP_MOVE_WIDE_16;
        default:
            return dex::OP_MOVE_16;
    }
}

dex::u4 RegisterOf(lir::Operand *operand) {
    RegisterReader reader;
    operand->Accept(&reader);
    return reader.reg;
}

class SingleRegisterProbe : public lir::Visitor {
public:
    bool found = false;
    dex::u4 reg = 0;

    bool Visit(lir::VReg *vreg) override {
        found = true;
        reg = vreg->reg;
        return true;
    }

    bool Visit(lir::VRegPair *pair) override {
        found = true;
        reg = pair->base_reg;
        return true;
    }
};

bool OnlyReadsFirstRegister(dex::Opcode opcode) {
    return (opcode >= dex::OP_IPUT && opcode <= dex::OP_IPUT_SHORT) ||
           (opcode >= dex::OP_SPUT && opcode <= dex::OP_SPUT_SHORT) ||
           (opcode >= dex::OP_APUT && opcode <= dex::OP_APUT_SHORT) ||
           (opcode >= dex::OP_IF_EQ && opcode <= dex::OP_IF_LEZ) ||
           opcode == dex::OP_RETURN || opcode == dex::OP_RETURN_WIDE || opcode == dex::OP_RETURN_OBJECT ||
           opcode == dex::OP_THROW || opcode == dex::OP_MONITOR_ENTER || opcode == dex::OP_MONITOR_EXIT ||
           opcode == dex::OP_CHECK_CAST || opcode == dex::OP_PACKED_SWITCH || opcode == dex::OP_SPARSE_SWITCH ||
           opcode == dex::OP_FILL_ARRAY_DATA;
}

bool IsInitInvoke(lir::Bytecode *bytecode) {
    if (bytecode->opcode != dex::OP_INVOKE_DIRECT && bytecode->opcode != dex::OP_INVOKE_DIRECT_RANGE) {
        return false;
    }
    return std::strcmp(bytecode->CastOperand<lir::Method>(1)->ir_method->name->c_str(), kInitName) == 0;
}

std::set<lir::Bytecode *> DelegationsOf(const std::vector<lir::Bytecode *> &bytecodes, ir::EncodedMethod *method) {
    std::set<lir::Bytecode *> delegations;
    if ((method->access_flags & dex::kAccConstructor) == 0 || (method->access_flags & dex::kAccStatic) != 0) {
        return delegations;
    }
    std::set<dex::u4> aliases = {static_cast<dex::u4>(method->code->registers - method->code->ins_count)};
    for (auto *bytecode : bytecodes) {
        const dex::Opcode opcode = bytecode->opcode;
        if (opcode == dex::OP_MOVE_OBJECT || opcode == dex::OP_MOVE_OBJECT_FROM16 ||
            opcode == dex::OP_MOVE_OBJECT_16) {
            const dex::u4 to = RegisterOf(bytecode->operands[0]);
            if (aliases.count(RegisterOf(bytecode->operands[1])) != 0) {
                aliases.insert(to);
            } else {
                aliases.erase(to);
            }
            continue;
        }
        if (IsInitInvoke(bytecode)) {
            const auto registers = RegistersOf(bytecode->operands[0]);
            if (!registers.empty() && aliases.count(registers[0]) != 0) {
                delegations.insert(bytecode);
            }
            continue;
        }
        if (bytecode->operands.empty() || OnlyReadsFirstRegister(opcode)) {
            continue;
        }
        SingleRegisterProbe probe;
        bytecode->operands[0]->Accept(&probe);
        if (probe.found) {
            aliases.erase(probe.reg);
        }
    }
    return delegations;
}

struct Located {
    std::string error;
    std::shared_ptr<ir::DexFile> dex_ir;
    ir::Class *owner = nullptr;
    ir::EncodedMethod *method = nullptr;
};

Located Locate(dex::Reader &reader, const MethodSpec &target) {
    Located located;
    dex::u4 class_index = reader.FindClassIndex(target.owner.c_str());
    if (class_index == dex::kNoIndex) {
        located.error = "class " + target.owner + " is not defined in this dex";
        return located;
    }
    reader.CreateClassIr(class_index);
    located.dex_ir = reader.GetIr();
    for (const auto &ir_class : located.dex_ir->classes) {
        if (target.owner == ir_class->type->descriptor->c_str()) {
            located.owner = ir_class.get();
            break;
        }
    }
    if (located.owner == nullptr) {
        located.error = "class " + target.owner + " has no IR";
        return located;
    }
    auto match = [&](ir::EncodedMethod *method) {
        return target.name == method->decl->name->c_str() &&
               target.signature == method->decl->prototype->Signature();
    };
    for (auto *method : located.owner->direct_methods) {
        if (match(method)) {
            located.method = method;
        }
    }
    for (auto *method : located.owner->virtual_methods) {
        if (match(method)) {
            located.method = method;
        }
    }
    if (located.method == nullptr) {
        located.error = "method " + target.name + target.signature + " is not declared in " + target.owner;
    } else if (located.method->code == nullptr) {
        located.error = "method " + target.name + target.signature + " has no code";
    } else if (target.name == "<clinit>") {
        located.error = "static initializers are not supported";
    }
    return located;
}

class Emitter {
public:
    explicit Emitter(lir::CodeIr *code_ir) : code_ir_(code_ir) {}

    lir::VReg *Reg(dex::u4 reg) { return code_ir_->Alloc<lir::VReg>(reg); }

    lir::VRegPair *Pair(dex::u4 reg) { return code_ir_->Alloc<lir::VRegPair>(reg); }

    lir::VRegRange *Range(dex::u4 base, int count) { return code_ir_->Alloc<lir::VRegRange>(base, count); }

    lir::Const32 *Const(dex::u4 value) { return code_ir_->Alloc<lir::Const32>(value); }

    lir::Type *Type(ir::Type *type) { return code_ir_->Alloc<lir::Type>(type, type->orig_index); }

    lir::Method *Method(ir::MethodDecl *decl) { return code_ir_->Alloc<lir::Method>(decl, decl->orig_index); }

    lir::VRegList *List(std::vector<dex::u4> registers) {
        auto *list = code_ir_->Alloc<lir::VRegList>();
        list->registers = std::move(registers);
        return list;
    }

    lir::Bytecode *Make(dex::Opcode opcode, std::vector<lir::Operand *> operands) {
        auto *bytecode = code_ir_->Alloc<lir::Bytecode>();
        bytecode->opcode = opcode;
        bytecode->operands = std::move(operands);
        return bytecode;
    }

    void Append(dex::Opcode opcode, std::vector<lir::Operand *> operands) {
        code_ir_->instructions.push_back(Make(opcode, std::move(operands)));
    }

private:
    lir::CodeIr *code_ir_;
};

std::vector<ir::Type *> ParamsOf(ir::Proto *proto);

dex::Opcode RangeInvokeFor(const std::string &kind) {
    if (kind == "virtual") {
        return dex::OP_INVOKE_VIRTUAL_RANGE;
    }
    if (kind == "direct" || kind == kNewKind) {
        return dex::OP_INVOKE_DIRECT_RANGE;
    }
    if (kind == "interface") {
        return dex::OP_INVOKE_INTERFACE_RANGE;
    }
    return dex::OP_INVOKE_STATIC_RANGE;
}

class Generator {
public:
    Generator(std::shared_ptr<ir::DexFile> dex_ir, ir::Class *generated)
            : dex_ir_(std::move(dex_ir)), builder_(dex_ir_), generated_(generated) {
        object_type_ = builder_.GetType(kObjectDescriptor);
        object_array_type_ = builder_.GetType(kObjectArrayDescriptor);
        dispatch_type_ = builder_.GetType(kDispatchDescriptor);
        int_type_ = builder_.GetType("I");
        void_type_ = builder_.GetType("V");
        dispatch_proto_ = builder_.GetProto(
                object_type_, builder_.GetTypeList({int_type_, object_type_, object_array_type_}));
        call_proto_ = builder_.GetProto(
                object_type_, builder_.GetTypeList({int_type_, object_type_, object_type_, object_array_type_}));
    }

    ir::Builder &builder() { return builder_; }

    ir::Type *void_type() { return void_type_; }

    ir::MethodDecl *Bridge(const std::string &name, const char *dispatch_method, int id, bool has_receiver,
                           const std::vector<ir::Type *> &params, ir::Type *return_type, bool has_caller = false) {
        const bool is_call = std::strcmp(dispatch_method, kDispatchCall) == 0;
        std::vector<ir::Type *> bridge_params;
        if (has_caller) {
            bridge_params.push_back(object_type_);
        }
        if (has_receiver) {
            bridge_params.push_back(object_type_);
        }
        for (auto *param : params) {
            bridge_params.push_back(
                    param->GetCategory() == ir::Type::Category::Reference ? object_type_ : param);
        }
        auto *proto = builder_.GetProto(return_type, builder_.GetTypeList(bridge_params));
        auto *decl = builder_.GetMethodDecl(builder_.GetAsciiString(name.c_str()), proto, generated_->type);

        dex::u2 ins = 0;
        for (auto *param : bridge_params) {
            ins += param->GetCategory() == ir::Type::Category::WideScalar ? 2 : 1;
        }

        auto *code = dex_ir_->Alloc<ir::Code>();
        code->registers = kBridgeLocals + ins;
        code->ins_count = ins;

        auto *method = dex_ir_->Alloc<ir::EncodedMethod>();
        method->decl = decl;
        method->code = code;
        method->access_flags = dex::kAccPublic | dex::kAccStatic | dex::kAccSynthetic;
        generated_->direct_methods.push_back(method);

        lir::CodeIr code_ir(method, dex_ir_);
        Emitter emit(&code_ir);

        const dex::u4 id_reg = 0;
        const dex::u4 caller_reg = 1;
        const dex::u4 receiver_reg = 2;
        const dex::u4 array_reg = 3;
        const dex::u4 index_reg = 4;
        const dex::u4 box_reg = 5;
        const dex::u4 first_in = kBridgeLocals + (has_caller ? 1 : 0);

        emit.Append(dex::OP_CONST, {emit.Reg(index_reg), emit.Const(static_cast<dex::u4>(params.size()))});
        emit.Append(dex::OP_NEW_ARRAY, {emit.Reg(array_reg), emit.Reg(index_reg), emit.Type(object_array_type_)});

        dex::u4 reg = first_in + (has_receiver ? 1 : 0);
        dex::u4 index = 0;
        for (auto *param : params) {
            const char shorty = *param->descriptor->c_str();
            const auto category = param->GetCategory();
            dex::u4 source = reg;
            if (category != ir::Type::Category::Reference) {
                const BoxInfo *box = BoxFor(shorty);
                auto *box_type = builder_.GetType(box->box);
                auto *value_of = builder_.GetMethodDecl(
                        builder_.GetAsciiString("valueOf"),
                        builder_.GetProto(box_type, builder_.GetTypeList({param})), box_type);
                const int width = category == ir::Type::Category::WideScalar ? 2 : 1;
                emit.Append(dex::OP_INVOKE_STATIC_RANGE, {emit.Range(reg, width), emit.Method(value_of)});
                emit.Append(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(box_reg)});
                source = box_reg;
                reg += width;
            } else {
                reg += 1;
            }
            emit.Append(dex::OP_CONST, {emit.Reg(index_reg), emit.Const(index++)});
            emit.Append(dex::OP_APUT_OBJECT, {emit.Reg(source), emit.Reg(array_reg), emit.Reg(index_reg)});
        }

        emit.Append(dex::OP_CONST, {emit.Reg(id_reg), emit.Const(static_cast<dex::u4>(id))});
        if (has_receiver) {
            emit.Append(dex::OP_MOVE_OBJECT_FROM16, {emit.Reg(receiver_reg), emit.Reg(first_in)});
        } else {
            emit.Append(dex::OP_CONST, {emit.Reg(receiver_reg), emit.Const(0)});
        }
        if (is_call) {
            if (has_caller) {
                emit.Append(dex::OP_MOVE_OBJECT_FROM16, {emit.Reg(caller_reg), emit.Reg(kBridgeLocals)});
            } else {
                emit.Append(dex::OP_CONST, {emit.Reg(caller_reg), emit.Const(0)});
            }
            auto *dispatch = builder_.GetMethodDecl(builder_.GetAsciiString(dispatch_method), call_proto_,
                                                    dispatch_type_);
            emit.Append(dex::OP_INVOKE_STATIC_RANGE, {emit.Range(id_reg, 4), emit.Method(dispatch)});
        } else {
            auto *dispatch = builder_.GetMethodDecl(builder_.GetAsciiString(dispatch_method), dispatch_proto_,
                                                    dispatch_type_);
            emit.Append(dex::OP_INVOKE_STATIC,
                        {emit.List({id_reg, receiver_reg, array_reg}), emit.Method(dispatch)});
        }

        const char return_shorty = *return_type->descriptor->c_str();
        switch (return_type->GetCategory()) {
            case ir::Type::Category::Void:
                emit.Append(dex::OP_RETURN_VOID, {});
                break;
            case ir::Type::Category::Reference:
                emit.Append(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(0)});
                if (return_type != object_type_) {
                    emit.Append(dex::OP_CHECK_CAST, {emit.Reg(0), emit.Type(return_type)});
                }
                emit.Append(dex::OP_RETURN_OBJECT, {emit.Reg(0)});
                break;
            default: {
                const BoxInfo *box = BoxFor(return_shorty);
                auto *box_type = builder_.GetType(box->box);
                auto *unbox = builder_.GetMethodDecl(
                        builder_.GetAsciiString(box->unbox),
                        builder_.GetProto(return_type, nullptr), box_type);
                emit.Append(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(0)});
                emit.Append(dex::OP_CHECK_CAST, {emit.Reg(0), emit.Type(box_type)});
                emit.Append(dex::OP_INVOKE_VIRTUAL_RANGE, {emit.Range(0, 1), emit.Method(unbox)});
                if (return_type->GetCategory() == ir::Type::Category::WideScalar) {
                    emit.Append(dex::OP_MOVE_RESULT_WIDE, {emit.Pair(0)});
                    emit.Append(dex::OP_RETURN_WIDE, {emit.Pair(0)});
                } else {
                    emit.Append(dex::OP_MOVE_RESULT, {emit.Reg(0)});
                    emit.Append(dex::OP_RETURN, {emit.Reg(0)});
                }
                break;
            }
        }

        code_ir.Assemble();
        return decl;
    }

    ir::Class *Invoker(const std::string &descriptor, dex::Opcode opcode, ir::MethodDecl *target,
                       ir::Type *receiver_type, const std::vector<ir::Type *> &params, bool construct = false) {
        auto *type = builder_.GetType(descriptor.c_str());
        auto *invoker = dex_ir_->Alloc<ir::Class>();
        invoker->type = type;
        type->class_def = invoker;
        invoker->access_flags = dex::kAccPublic | dex::kAccFinal | dex::kAccSynthetic;
        invoker->super_class = object_type_;
        invoker->interfaces = builder_.GetTypeList({builder_.GetType(kInvokerDescriptor)});
        invoker->source_file = generated_->source_file;
        invoker->orig_index = dex_ir_->classes_indexes.AllocateIndex();
        dex_ir_->classes_map[invoker->orig_index] = invoker;

        {
            auto *code = dex_ir_->Alloc<ir::Code>();
            code->registers = 1;
            code->ins_count = 1;
            auto *method = dex_ir_->Alloc<ir::EncodedMethod>();
            method->decl = builder_.GetMethodDecl(builder_.GetAsciiString("<init>"),
                                                  builder_.GetProto(void_type_, nullptr), type);
            method->code = code;
            method->access_flags = dex::kAccPublic | dex::kAccConstructor;
            invoker->direct_methods.push_back(method);
            lir::CodeIr code_ir(method, dex_ir_);
            Emitter emit(&code_ir);
            auto *super_init = builder_.GetMethodDecl(builder_.GetAsciiString("<init>"),
                                                      builder_.GetProto(void_type_, nullptr), object_type_);
            emit.Append(dex::OP_INVOKE_DIRECT, {emit.List({0}), emit.Method(super_init)});
            emit.Append(dex::OP_RETURN_VOID, {});
            code_ir.Assemble();
        }

        dex::u4 width = receiver_type != nullptr ? 1 : 0;
        for (auto *param : params) {
            width += param->GetCategory() == ir::Type::Category::WideScalar ? 2 : 1;
        }
        const dex::u4 locals = std::max<dex::u4>(3, 1 + width);
        const dex::u4 receiver_in = locals + 1;
        const dex::u4 args_in = locals + 2;

        auto *code = dex_ir_->Alloc<ir::Code>();
        code->registers = static_cast<dex::u2>(locals + 3);
        code->ins_count = 3;
        auto *method = dex_ir_->Alloc<ir::EncodedMethod>();
        method->decl = builder_.GetMethodDecl(
                builder_.GetAsciiString(kInvokeName),
                builder_.GetProto(object_type_, builder_.GetTypeList({object_type_, object_array_type_})), type);
        method->code = code;
        method->access_flags = dex::kAccPublic | dex::kAccFinal;
        invoker->virtual_methods.push_back(method);

        lir::CodeIr code_ir(method, dex_ir_);
        Emitter emit(&code_ir);
        dex::u4 slot = 1;
        if (construct) {
            emit.Append(dex::OP_NEW_INSTANCE, {emit.Reg(slot), emit.Type(receiver_type)});
            slot++;
        } else if (receiver_type != nullptr) {
            emit.Append(dex::OP_MOVE_OBJECT_FROM16, {emit.Reg(slot), emit.Reg(receiver_in)});
            if (receiver_type != object_type_) {
                emit.Append(dex::OP_CHECK_CAST, {emit.Reg(slot), emit.Type(receiver_type)});
            }
            slot++;
        }
        dex::u4 index = 0;
        for (auto *param : params) {
            emit.Append(dex::OP_CONST, {emit.Reg(0), emit.Const(index++)});
            emit.Append(dex::OP_AGET_OBJECT, {emit.Reg(slot), emit.Reg(args_in), emit.Reg(0)});
            const auto category = param->GetCategory();
            if (category == ir::Type::Category::Reference) {
                if (param != object_type_) {
                    emit.Append(dex::OP_CHECK_CAST, {emit.Reg(slot), emit.Type(param)});
                }
                slot++;
                continue;
            }
            const BoxInfo *box = BoxFor(*param->descriptor->c_str());
            auto *box_type = builder_.GetType(box->box);
            auto *unbox = builder_.GetMethodDecl(builder_.GetAsciiString(box->unbox),
                                                 builder_.GetProto(param, nullptr), box_type);
            emit.Append(dex::OP_CHECK_CAST, {emit.Reg(slot), emit.Type(box_type)});
            emit.Append(dex::OP_INVOKE_VIRTUAL_RANGE, {emit.Range(slot, 1), emit.Method(unbox)});
            if (category == ir::Type::Category::WideScalar) {
                emit.Append(dex::OP_MOVE_RESULT_WIDE, {emit.Pair(slot)});
                slot += 2;
            } else {
                emit.Append(dex::OP_MOVE_RESULT, {emit.Reg(slot)});
                slot++;
            }
        }
        emit.Append(opcode, {emit.Range(1, static_cast<int>(width)), emit.Method(target)});

        ir::Type *return_type = target->prototype->return_type;
        switch (return_type->GetCategory()) {
            case ir::Type::Category::Void:
                if (construct) {
                    emit.Append(dex::OP_MOVE_OBJECT, {emit.Reg(0), emit.Reg(1)});
                } else {
                    emit.Append(dex::OP_CONST, {emit.Reg(0), emit.Const(0)});
                }
                break;
            case ir::Type::Category::Reference:
                emit.Append(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(0)});
                break;
            default: {
                const BoxInfo *box = BoxFor(*return_type->descriptor->c_str());
                auto *box_type = builder_.GetType(box->box);
                auto *value_of = builder_.GetMethodDecl(
                        builder_.GetAsciiString("valueOf"),
                        builder_.GetProto(box_type, builder_.GetTypeList({return_type})), box_type);
                const bool wide = return_type->GetCategory() == ir::Type::Category::WideScalar;
                if (wide) {
                    emit.Append(dex::OP_MOVE_RESULT_WIDE, {emit.Pair(0)});
                } else {
                    emit.Append(dex::OP_MOVE_RESULT, {emit.Reg(0)});
                }
                emit.Append(dex::OP_INVOKE_STATIC_RANGE, {emit.Range(0, wide ? 2 : 1), emit.Method(value_of)});
                emit.Append(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(0)});
                break;
            }
        }
        emit.Append(dex::OP_RETURN_OBJECT, {emit.Reg(0)});
        code_ir.Assemble();
        return invoker;
    }

private:
    std::shared_ptr<ir::DexFile> dex_ir_;
    ir::Builder builder_;
    ir::Class *generated_;
    ir::Type *object_type_ = nullptr;
    ir::Type *object_array_type_ = nullptr;
    ir::Type *dispatch_type_ = nullptr;
    ir::Type *int_type_ = nullptr;
    ir::Type *void_type_ = nullptr;
    ir::Proto *dispatch_proto_ = nullptr;
    ir::Proto *call_proto_ = nullptr;
};

std::vector<ir::Type *> ParamsOf(ir::Proto *proto) {
    return proto->param_types == nullptr ? std::vector<ir::Type *>() : proto->param_types->types;
}

dex::Opcode MoveResultFor(ir::Type *type) {
    switch (type->GetCategory()) {
        case ir::Type::Category::WideScalar:
            return dex::OP_MOVE_RESULT_WIDE;
        case ir::Type::Category::Reference:
            return dex::OP_MOVE_RESULT_OBJECT;
        default:
            return dex::OP_MOVE_RESULT;
    }
}

struct MallocAllocator : public dex::Writer::Allocator {
    void *Allocate(size_t size) override { return ::malloc(size); }

    void Free(void *ptr) override { ::free(ptr); }
};

}

bool ContainsClass(const uint8_t *image, size_t size, const std::string &descriptor) {
    if (!ValidateStructure(image, size).empty()) {
        return false;
    }
    dex::Reader reader(image, size);
    return reader.FindClassIndex(descriptor.c_str()) != dex::kNoIndex;
}

ScanResult Scan(const uint8_t *image, size_t size, const MethodSpec &target) {
    ScanResult result;
    if (auto error = ValidateStructure(image, size); !error.empty()) {
        result.error = error;
        return result;
    }
    dex::Reader reader(image, size);
    Located located = Locate(reader, target);
    if (!located.error.empty()) {
        result.error = located.error;
        return result;
    }
    if (auto error = ValidateCode(image, located.method->code); !error.empty()) {
        result.error = "cannot rewrite the method body: " + error;
        return result;
    }
    result.is_static = (located.method->access_flags & dex::kAccStatic) != 0;
    lir::CodeIr code_ir(located.method, located.dex_ir);
    BytecodeCollector bytecodes;
    code_ir.Accept(&bytecodes);
    const auto delegations = DelegationsOf(bytecodes.bytecodes, located.method);
    RefCollector collector;
    collector.delegations = &delegations;
    code_ir.Accept(&collector);
    result.refs = std::move(collector.refs);
    return result;
}

PatchResult Patch(const uint8_t *image, size_t size, PatchRequest &request) {
    PatchResult result;
    if (auto error = ValidateStructure(image, size); !error.empty()) {
        result.error = error;
        return result;
    }
    dex::Reader reader(image, size);
    Located located = Locate(reader, request.target);
    if (!located.error.empty()) {
        result.error = located.error;
        return result;
    }
    if (auto error = ValidateCode(image, located.method->code); !error.empty()) {
        result.error = "cannot rewrite the method body: " + error;
        return result;
    }
    auto dex_ir = located.dex_ir;
    ir::EncodedMethod *original = located.method;
    ir::Type *owner_type = located.owner->type;
    ir::String *source_file = located.owner->source_file;
    const bool is_static = (original->access_flags & dex::kAccStatic) != 0;

    ir::Builder builder(dex_ir);
    auto *generated_type = builder.GetType(request.generated_class.c_str());
    if (generated_type->class_def != nullptr) {
        result.error = "generated class name collides with " + request.generated_class;
        return result;
    }
    auto *generated = dex_ir->Alloc<ir::Class>();
    generated->type = generated_type;
    generated_type->class_def = generated;
    generated->access_flags = dex::kAccPublic | dex::kAccFinal | dex::kAccSynthetic;
    generated->super_class = builder.GetType(kObjectDescriptor);
    generated->source_file = source_file;
    generated->orig_index = dex_ir->classes_indexes.AllocateIndex();
    dex_ir->classes_map[generated->orig_index] = generated;

    std::vector<ir::Type *> body_params;
    if (!is_static) {
        body_params.push_back(owner_type);
    }
    for (auto *param : ParamsOf(original->decl->prototype)) {
        body_params.push_back(param);
    }
    auto *body_proto = builder.GetProto(original->decl->prototype->return_type, builder.GetTypeList(body_params));
    auto *body = dex_ir->Alloc<ir::EncodedMethod>();
    body->decl = builder.GetMethodDecl(builder.GetAsciiString(kBodyName), body_proto, generated_type);
    body->code = original->code;
    body->access_flags = dex::kAccPublic | dex::kAccStatic;
    generated->direct_methods.push_back(body);

    ir::Code *kept_code = body->code;
    ir::DebugInfo *kept_debug = kept_code->debug_info;
    owner_type->class_def = nullptr;
    for (auto it = dex_ir->classes_map.begin(); it != dex_ir->classes_map.end();) {
        it = it->second == located.owner ? dex_ir->classes_map.erase(it) : std::next(it);
    }
    std::erase_if(dex_ir->classes, [&](const auto &node) { return node.get() == located.owner; });
    std::erase_if(dex_ir->code, [&](const auto &node) { return node.get() != kept_code; });
    std::erase_if(dex_ir->debug_info, [&](const auto &node) { return node.get() != kept_debug; });
    dex_ir->annotations_directories.clear();
    dex_ir->field_annotations.clear();
    dex_ir->method_annotations.clear();
    dex_ir->param_annotations.clear();
    dex_ir->annotation_set_ref_lists.clear();
    dex_ir->annotation_sets.clear();
    dex_ir->annotations.clear();
    dex_ir->annotation_elements.clear();
    dex_ir->encoded_arrays.clear();
    dex_ir->encoded_values.clear();

    Generator generator(dex_ir, generated);
    std::map<int, ir::MethodDecl *> site_bridges;
    std::map<int, ir::MethodDecl *> accessor_bridges;
    std::map<int, ir::MethodDecl *> site_targets;

    {
        lir::CodeIr code_ir(body, dex_ir);
        Emitter emit(&code_ir);
        BytecodeCollector collector;
        code_ir.Accept(&collector);
        if (!is_static && collector.debug_header != nullptr) {
            auto &names = collector.debug_header->param_names;
            names.insert(names.begin(), nullptr);
        }

        std::vector<int> seen(request.sites.size(), 0);
        const auto delegations = DelegationsOf(collector.bytecodes, original);

        const bool pass_caller = !is_static;
        const bool field_sites = std::any_of(request.sites.begin(), request.sites.end(),
                                             [](const CallSiteSpec &site) { return site.target != 'M'; });
        dex::u4 caller_reg = 0;
        dex::u4 args_base = 0;
        if (pass_caller || field_sites) {
            int max_width = 0;
            for (const auto &site : request.sites) {
                if (site.target != 'M') {
                    max_width = std::max(max_width, 3);
                }
            }
            for (auto *bytecode : collector.bytecodes) {
                if (InvokeKind(bytecode->opcode) == nullptr) {
                    continue;
                }
                auto *decl = bytecode->CastOperand<lir::Method>(1)->ir_method;
                for (const auto &site : request.sites) {
                    if (site.name == decl->name->c_str() && site.signature == decl->prototype->Signature()) {
                        max_width = std::max(max_width, static_cast<int>(RegistersOf(bytecode->operands[0]).size()));
                    }
                }
            }
            const int count = max_width + (pass_caller ? 1 : 0);
            if (count > 256) {
                result.error = "call site has too many arguments";
                return result;
            }
            auto *first = *code_ir.instructions.begin();
            const dex::u4 registers = body->code->registers;
            const dex::u4 this_reg = registers - body->code->ins_count;
            slicer::AllocateScratchRegs scratch(count, false);
            scratch.Apply(&code_ir);
            if (body->code->registers != registers + static_cast<dex::u4>(count)) {
                result.error = "cannot allocate scratch registers";
                return result;
            }
            caller_reg = registers;
            args_base = registers + (pass_caller ? 1 : 0);
            if (pass_caller) {
                code_ir.instructions.InsertBefore(first, emit.Make(dex::OP_MOVE_OBJECT_16,
                                                                   {emit.Reg(caller_reg), emit.Reg(this_reg)}));
            }
        }

        auto value_site = [&](lir::Bytecode *anchor, bool after, dex::u4 reg, ir::Type *type,
                              ir::MethodDecl *bridge) {
            const bool wide = type->GetCategory() == ir::Type::Category::WideScalar;
            lir::Operand *value = wide ? static_cast<lir::Operand *>(emit.Pair(reg))
                                       : static_cast<lir::Operand *>(emit.Reg(reg));
            lir::Operand *slot = wide ? static_cast<lir::Operand *>(emit.Pair(args_base))
                                      : static_cast<lir::Operand *>(emit.Reg(args_base));
            const dex::u4 range_base = pass_caller ? caller_reg : args_base;
            const dex::u4 end = args_base + (wide ? 2 : 1);
            std::vector<lir::Bytecode *> sequence = {
                    emit.Make(MoveFor(type), {slot, value}),
                    emit.Make(dex::OP_INVOKE_STATIC_RANGE,
                              {emit.Range(range_base, static_cast<int>(end - range_base)), emit.Method(bridge)}),
                    emit.Make(MoveResultFor(type), {wide ? static_cast<lir::Operand *>(emit.Pair(reg))
                                                         : static_cast<lir::Operand *>(emit.Reg(reg))}),
            };
            lir::Instruction *position = after ? anchor->next : anchor;
            for (auto *instruction : sequence) {
                if (position == nullptr) {
                    code_ir.instructions.push_back(instruction);
                } else {
                    code_ir.instructions.InsertBefore(position, instruction);
                }
            }
        };

        for (auto *bytecode : collector.bytecodes) {
            const bool is_string = bytecode->opcode == dex::OP_CONST_STRING ||
                                   bytecode->opcode == dex::OP_CONST_STRING_JUMBO;
            const bool is_return = bytecode->opcode == dex::OP_RETURN || bytecode->opcode == dex::OP_RETURN_WIDE ||
                                   bytecode->opcode == dex::OP_RETURN_OBJECT;
            if (is_string || is_return) {
                ir::Type *type = is_string ? generator.builder().GetType("Ljava/lang/String;")
                                           : original->decl->prototype->return_type;
                const std::string literal =
                        is_string ? std::string(bytecode->CastOperand<lir::String>(1)->ir_string->c_str()) : "";
                ir::MethodDecl *value_bridge = nullptr;
                for (size_t i = 0; i < request.sites.size(); i++) {
                    auto &site = request.sites[i];
                    if (site.target != (is_string ? 'S' : 'X') || (is_string && FromHex(site.name) != literal)) {
                        continue;
                    }
                    const int position = seen[i]++;
                    if (value_bridge != nullptr || (site.occurrence >= 0 && site.occurrence != position)) {
                        continue;
                    }
                    site.kind = is_string ? "const-string" : "return";
                    site.hits++;
                    auto &cached = site_bridges[site.id];
                    if (cached == nullptr) {
                        cached = generator.Bridge("site$" + std::to_string(site.id), kDispatchCall, site.id, false,
                                                  {type}, type, pass_caller);
                    }
                    value_bridge = cached;
                }
                if (value_bridge != nullptr) {
                    value_site(bytecode, is_string, RegisterOf(bytecode->operands[0]), type, value_bridge);
                }
                continue;
            }
            if (const char *kind = InvokeKind(bytecode->opcode)) {
                auto *decl = bytecode->CastOperand<lir::Method>(1)->ir_method;
                const std::string owner = decl->parent->descriptor->c_str();
                const std::string name = decl->name->c_str();
                const std::string signature = decl->prototype->Signature();
                const bool delegation = delegations.count(bytecode) != 0;
                const bool construction = !delegation && IsInitInvoke(bytecode);
                if (delegation) {
                    kind = kInitKind;
                } else if (construction) {
                    kind = kNewKind;
                }
                const bool has_receiver = std::strcmp(kind, "static") != 0;
                ir::MethodDecl *bridge = nullptr;
                bool from_site = false;

                for (size_t i = 0; i < request.sites.size(); i++) {
                    auto &site = request.sites[i];
                    if (site.target != 'M' || site.name != name || site.signature != signature ||
                        std::find(site.owners.begin(), site.owners.end(), owner) == site.owners.end()) {
                        continue;
                    }
                    const int position = seen[i]++;
                    if (bridge != nullptr || (site.occurrence >= 0 && site.occurrence != position)) {
                        continue;
                    }
                    if (delegation) {
                        result.error = "the super or this call of a constructor cannot be hooked as a call site";
                        return result;
                    }
                    if (!site.kind.empty() && site.kind != kind) {
                        result.error = "call site " + name + signature + " mixes invoke kinds";
                        return result;
                    }
                    site.kind = kind;
                    site.hits++;
                    if (site_targets.find(site.id) == site_targets.end()) {
                        site_targets[site.id] = decl;
                    }
                    auto &cached = site_bridges[site.id];
                    if (cached == nullptr) {
                        cached = generator.Bridge("site$" + std::to_string(site.id), kDispatchCall, site.id,
                                                  has_receiver && !construction, ParamsOf(decl->prototype),
                                                  construction ? decl->parent : decl->prototype->return_type,
                                                  pass_caller);
                    }
                    bridge = cached;
                    from_site = true;
                }

                for (auto &accessor : request.accessors) {
                    if (bridge != nullptr) {
                        break;
                    }
                    const auto &ref = accessor.ref;
                    if (ref.kind != 'M' || ref.op != kind || ref.owner != owner || ref.name != name ||
                        ref.signature != signature) {
                        continue;
                    }
                    accessor.hits++;
                    auto &cached = accessor_bridges[accessor.id];
                    if (cached == nullptr) {
                        cached = generator.Bridge("access$" + std::to_string(accessor.id), kDispatchAccess,
                                                  accessor.id, has_receiver, ParamsOf(decl->prototype),
                                                  decl->prototype->return_type);
                    }
                    bridge = cached;
                }

                if (bridge != nullptr) {
                    const bool creates = from_site && construction;
                    if (creates) {
                        const auto flat = RegistersOf(bytecode->operands[0]);
                        auto *result_move = emit.Make(dex::OP_MOVE_RESULT_OBJECT, {emit.Reg(flat[0])});
                        if (bytecode->next == nullptr) {
                            code_ir.instructions.push_back(result_move);
                        } else {
                            code_ir.instructions.InsertBefore(bytecode->next, result_move);
                        }
                    }
                    if (creates && !pass_caller) {
                        const auto flat = RegistersOf(bytecode->operands[0]);
                        if (IsRange(bytecode->opcode)) {
                            bytecode->opcode = dex::OP_INVOKE_STATIC_RANGE;
                            bytecode->operands[0] = emit.Range(flat[0] + 1, static_cast<int>(flat.size()) - 1);
                        } else {
                            bytecode->opcode = dex::OP_INVOKE_STATIC;
                            bytecode->operands[0] = emit.List(std::vector<dex::u4>(flat.begin() + 1, flat.end()));
                        }
                    } else if (from_site && pass_caller) {
                        const auto flat = RegistersOf(bytecode->operands[0]);
                        dex::u4 slot = caller_reg + 1;
                        size_t index = 0;
                        if (creates) {
                            index++;
                        } else if (has_receiver) {
                            code_ir.instructions.InsertBefore(
                                    bytecode, emit.Make(dex::OP_MOVE_OBJECT_16, {emit.Reg(slot++), emit.Reg(flat[index++])}));
                        }
                        for (auto *param : ParamsOf(decl->prototype)) {
                            switch (param->GetCategory()) {
                                case ir::Type::Category::Reference:
                                    code_ir.instructions.InsertBefore(
                                            bytecode, emit.Make(dex::OP_MOVE_OBJECT_16,
                                                                {emit.Reg(slot), emit.Reg(flat[index])}));
                                    slot += 1;
                                    index += 1;
                                    break;
                                case ir::Type::Category::WideScalar:
                                    code_ir.instructions.InsertBefore(
                                            bytecode, emit.Make(dex::OP_MOVE_WIDE_16,
                                                                {emit.Pair(slot), emit.Pair(flat[index])}));
                                    slot += 2;
                                    index += 2;
                                    break;
                                default:
                                    code_ir.instructions.InsertBefore(
                                            bytecode, emit.Make(dex::OP_MOVE_16, {emit.Reg(slot), emit.Reg(flat[index])}));
                                    slot += 1;
                                    index += 1;
                                    break;
                            }
                        }
                        bytecode->opcode = dex::OP_INVOKE_STATIC_RANGE;
                        bytecode->operands[0] = emit.Range(caller_reg, static_cast<int>(slot - caller_reg));
                    } else {
                        bytecode->opcode = IsRange(bytecode->opcode) ? dex::OP_INVOKE_STATIC_RANGE
                                                                     : dex::OP_INVOKE_STATIC;
                    }
                    bytecode->operands[1] = emit.Method(bridge);
                }
                continue;
            }

            const char *kind = FieldKind(bytecode->opcode);
            if (kind == nullptr) {
                continue;
            }
            const bool is_instance = kind[0] == 'i';
            const bool is_get = kind[1] == 'g';
            auto *decl = bytecode->CastOperand<lir::Field>(is_instance ? 2 : 1)->ir_field;
            const std::string owner = decl->parent->descriptor->c_str();
            const std::string name = decl->name->c_str();
            const std::string signature = decl->type->descriptor->c_str();
            const bool wide = decl->type->GetCategory() == ir::Type::Category::WideScalar;

            ir::MethodDecl *site_bridge = nullptr;
            for (size_t i = 0; i < request.sites.size(); i++) {
                auto &site = request.sites[i];
                if (site.target != (is_get ? 'R' : 'W') || site.name != name || site.signature != signature ||
                    std::find(site.owners.begin(), site.owners.end(), owner) == site.owners.end()) {
                    continue;
                }
                const int position = seen[i]++;
                if (site_bridge != nullptr || (site.occurrence >= 0 && site.occurrence != position)) {
                    continue;
                }
                site.kind = kind;
                site.hits++;
                auto &cached = site_bridges[site.id];
                if (cached == nullptr) {
                    cached = generator.Bridge(
                            "site$" + std::to_string(site.id), kDispatchCall, site.id, is_instance,
                            is_get ? std::vector<ir::Type *>() : std::vector<ir::Type *>{decl->type},
                            is_get ? decl->type : generator.void_type(), pass_caller);
                }
                site_bridge = cached;
            }
            if (site_bridge != nullptr) {
                const dex::u4 value_reg = RegisterOf(bytecode->operands[0]);
                std::vector<dex::u4> flat;
                if (is_instance) {
                    flat.push_back(RegisterOf(bytecode->operands[1]));
                }
                if (!is_get) {
                    flat.push_back(value_reg);
                    if (wide) {
                        flat.push_back(value_reg + 1);
                    }
                }
                dex::u4 slot = args_base;
                if (is_instance) {
                    code_ir.instructions.InsertBefore(
                            bytecode, emit.Make(dex::OP_MOVE_OBJECT_16, {emit.Reg(slot++), emit.Reg(flat[0])}));
                }
                if (!is_get) {
                    const dex::Opcode move = decl->type->GetCategory() == ir::Type::Category::Reference
                                             ? dex::OP_MOVE_OBJECT_16
                                             : wide ? dex::OP_MOVE_WIDE_16 : dex::OP_MOVE_16;
                    lir::Operand *to = wide ? static_cast<lir::Operand *>(emit.Pair(slot))
                                            : static_cast<lir::Operand *>(emit.Reg(slot));
                    lir::Operand *from = wide ? static_cast<lir::Operand *>(emit.Pair(value_reg))
                                              : static_cast<lir::Operand *>(emit.Reg(value_reg));
                    code_ir.instructions.InsertBefore(bytecode, emit.Make(move, {to, from}));
                    slot += wide ? 2 : 1;
                }
                const dex::u4 range_base = pass_caller ? caller_reg : args_base;
                lir::Bytecode *invoke =
                        slot == range_base
                        ? emit.Make(dex::OP_INVOKE_STATIC, {emit.List({}), emit.Method(site_bridge)})
                        : emit.Make(dex::OP_INVOKE_STATIC_RANGE,
                                    {emit.Range(range_base, static_cast<int>(slot - range_base)),
                                     emit.Method(site_bridge)});
                code_ir.instructions.InsertBefore(bytecode, invoke);
                if (is_get) {
                    code_ir.instructions.InsertBefore(
                            bytecode, emit.Make(MoveResultFor(decl->type), {bytecode->operands[0]}));
                }
                code_ir.instructions.Remove(bytecode);
                continue;
            }

            for (auto &accessor : request.accessors) {
                const auto &ref = accessor.ref;
                if (ref.kind != 'F' || ref.op != kind || ref.owner != owner || ref.name != name ||
                    ref.signature != signature) {
                    continue;
                }
                accessor.hits++;
                auto &cached = accessor_bridges[accessor.id];
                if (cached == nullptr) {
                    cached = generator.Bridge(
                            "access$" + std::to_string(accessor.id), kDispatchAccess, accessor.id, is_instance,
                            is_get ? std::vector<ir::Type *>() : std::vector<ir::Type *>{decl->type},
                            is_get ? decl->type : generator.void_type());
                }
                const dex::u4 value_reg = RegisterOf(bytecode->operands[0]);
                lir::Bytecode *invoke;
                if (is_get) {
                    std::vector<dex::u4> registers;
                    if (is_instance) {
                        registers.push_back(RegisterOf(bytecode->operands[1]));
                    }
                    invoke = emit.Make(dex::OP_INVOKE_STATIC, {emit.List(registers), emit.Method(cached)});
                } else if (is_instance) {
                    std::vector<dex::u4> registers = {RegisterOf(bytecode->operands[1]), value_reg};
                    if (wide) {
                        registers.push_back(value_reg + 1);
                    }
                    invoke = emit.Make(dex::OP_INVOKE_STATIC, {emit.List(registers), emit.Method(cached)});
                } else {
                    invoke = emit.Make(dex::OP_INVOKE_STATIC_RANGE,
                                       {emit.Range(value_reg, wide ? 2 : 1), emit.Method(cached)});
                }
                code_ir.instructions.InsertBefore(bytecode, invoke);
                if (is_get) {
                    code_ir.instructions.InsertBefore(
                            bytecode, emit.Make(MoveResultFor(decl->type), {bytecode->operands[0]}));
                }
                code_ir.instructions.Remove(bytecode);
                break;
            }
        }

        code_ir.Assemble();
    }

    for (const auto &site : request.sites) {
        if (site.hits == 0) {
            if (site.target == 'S' || site.target == 'X') {
                result.error = site.target == 'S' ? "string constant \"" + FromHex(site.name) + "\" was not found"
                                                  : std::string("no return instruction matched");
            } else {
                result.error = std::string(site.target == 'M' ? "call site " : "field access ") + site.name +
                               (site.target == 'M' ? "" : ":") + site.signature + " was not found";
            }
            return result;
        }
    }

    const std::string base = request.generated_class.substr(0, request.generated_class.size() - 1);
    generator.Invoker(base + "$Body;", dex::OP_INVOKE_STATIC_RANGE, body->decl, is_static ? nullptr : owner_type,
                      ParamsOf(original->decl->prototype));
    for (const auto &site : request.sites) {
        if (site.target != 'M' || site.kind == "super") {
            continue;
        }
        ir::MethodDecl *decl = site_targets[site.id];
        generator.Invoker(base + "$Site" + std::to_string(site.id) + ";", RangeInvokeFor(site.kind), decl,
                          site.kind == "static" ? nullptr : decl->parent, ParamsOf(decl->prototype),
                          site.kind == kNewKind);
    }

    MallocAllocator allocator;
    size_t new_size = 0;
    dex::Writer writer(dex_ir);
    dex::u1 *new_image = writer.CreateImage(&allocator, &new_size, true);
    if (new_image == nullptr) {
        result.error = "dex writer failed";
        return result;
    }
    result.image.assign(new_image, new_image + new_size);
    allocator.Free(new_image);
    return result;
}


OriginalResult BuildOriginal(const OriginalRequest &request) {
    OriginalResult result;
    const std::string &shorty = request.shorty;
    const auto descriptor = request.generated_class;
    if (shorty.empty() || descriptor.size() < 3 || descriptor.front() != 'L' || descriptor.back() != ';') {
        result.error = "malformed original request";
        return result;
    }
    static const dex::u1 kMagic[] = {'d', 'e', 'x', '\n', '0', '3', '5', '\0'};
    auto dex_ir = std::make_shared<ir::DexFile>();
    dex_ir->magic = slicer::MemView(kMagic, sizeof(kMagic));

    ir::Builder builder(dex_ir);
    auto *object_type = builder.GetType(kObjectDescriptor);
    auto type_of = [&](char c, bool allow_void) -> ir::Type * {
        switch (c) {
            case 'L':
                return object_type;
            case 'V':
                return allow_void ? builder.GetType("V") : nullptr;
            case 'Z':
            case 'B':
            case 'C':
            case 'S':
            case 'I':
            case 'J':
            case 'F':
            case 'D':
                return builder.GetType(std::string(1, c).c_str());
            default:
                return nullptr;
        }
    };
    ir::Type *return_type = type_of(shorty[0], true);
    std::vector<ir::Type *> params;
    for (size_t i = 1; i < shorty.size(); i++) {
        ir::Type *param = type_of(shorty[i], false);
        if (param == nullptr) {
            return_type = nullptr;
            break;
        }
        params.push_back(param);
    }
    if (return_type == nullptr) {
        result.error = "malformed shorty " + shorty;
        return result;
    }

    auto *holder_type = builder.GetType(descriptor.c_str());
    auto *holder = dex_ir->Alloc<ir::Class>();
    holder->type = holder_type;
    holder_type->class_def = holder;
    holder->access_flags = dex::kAccPublic | dex::kAccFinal | dex::kAccSynthetic;
    holder->super_class = object_type;
    holder->orig_index = dex_ir->classes_indexes.AllocateIndex();
    dex_ir->classes_map[holder->orig_index] = holder;

    Generator generator(dex_ir, holder);
    ir::MethodDecl *original = generator.Bridge(kOriginalName, kDispatchCall, request.id, !request.is_static, params,
                                                return_type);
    generator.Bridge(kTwinName, kDispatchCall, request.id, !request.is_static, params, return_type);
    const std::string base = descriptor.substr(0, descriptor.size() - 1);
    generator.Invoker(base + "$Invoker;", dex::OP_INVOKE_STATIC_RANGE, original,
                      request.is_static ? nullptr : object_type, params);

    MallocAllocator allocator;
    size_t size = 0;
    dex::Writer writer(dex_ir);
    dex::u1 *image = writer.CreateImage(&allocator, &size, true);
    if (image == nullptr) {
        result.error = "dex writer failed";
        return result;
    }
    result.image.assign(image, image + size);
    allocator.Free(image);
    return result;
}

}
