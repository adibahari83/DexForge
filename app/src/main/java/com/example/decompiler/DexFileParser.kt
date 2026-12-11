package com.example.decompiler

internal data class DexProto(
  val returnType: String,
  val paramTypes: List<String>,
)

internal data class DexFieldRef(
  val classType: String,
  val type: String,
  val name: String,
)

internal data class DexMethodRef(
  val classType: String,
  val proto: DexProto,
  val name: String,
)

internal data class DexFieldDef(
  val ref: DexFieldRef,
  val accessFlags: Int,
  val initialValue: String? = null,
)

internal data class DexTryItem(
  val startAddr: Int,
  val insnCount: Int,
  val handlers: List<Pair<String, Int>>, // exception descriptor ("all" for catch-all) -> handlerAddr
)

internal data class DecodedInsn(
  val offset: Int,
  val opcode: Int,
  val spec: OpcodeSpec,
  val regs: IntArray,
  val literal: Long = 0L,
  val refIndex: Int = -1,
  val targetOffset: Int = -1,
  val isSwitchPayload: Boolean = false,
  val payloadComment: String? = null,
)

internal data class DexCodeItem(
  val registersSize: Int,
  val insSize: Int,
  val outsSize: Int,
  val tries: List<DexTryItem>,
  val instructions: List<DecodedInsn>,
)

internal data class DexMethodDef(
  val ref: DexMethodRef,
  val accessFlags: Int,
  val isDirect: Boolean,
  val code: DexCodeItem?,
)

internal data class DexClassDef(
  val descriptor: String,
  val accessFlags: Int,
  val superclass: String?,
  val interfaces: List<String>,
  val sourceFile: String?,
  val staticFields: List<DexFieldDef>,
  val instanceFields: List<DexFieldDef>,
  val directMethods: List<DexMethodDef>,
  val virtualMethods: List<DexMethodDef>,
)

internal class DexFileParser(private val bytes: ByteArray) {
  val isValid: Boolean
  val strings: List<String>
  val types: List<String>
  val protos: List<DexProto>
  val fields: List<DexFieldRef>
  val methods: List<DexMethodRef>
  val classes: List<DexClassDef>

  init {
    val reader = BinaryReader(bytes)
    val magic = if (bytes.size >= 112) reader.readFixedAscii(8) else ""
    isValid = magic.startsWith("dex\n")

    if (!isValid) {
      strings = emptyList()
      types = emptyList()
      protos = emptyList()
      fields = emptyList()
      methods = emptyList()
      classes = emptyList()
    } else {
      reader.seek(56)
      val stringIdsSize = reader.readInt().coerceIn(0, 1_000_000)
      val stringIdsOff = reader.readInt()
      val typeIdsSize = reader.readInt().coerceIn(0, 500_000)
      val typeIdsOff = reader.readInt()
      val protoIdsSize = reader.readInt().coerceIn(0, 500_000)
      val protoIdsOff = reader.readInt()
      val fieldIdsSize = reader.readInt().coerceIn(0, 500_000)
      val fieldIdsOff = reader.readInt()
      val methodIdsSize = reader.readInt().coerceIn(0, 500_000)
      val methodIdsOff = reader.readInt()
      val classDefsSize = reader.readInt().coerceIn(0, 200_000)
      val classDefsOff = reader.readInt()

      strings =
        List(stringIdsSize) { idx ->
          val dataOff = reader.readIntAt(stringIdsOff + idx * 4)
          if (dataOff > 0 && dataOff < bytes.size) {
            reader.seek(dataOff)
            reader.readMutf8String()
          } else ""
        }

      types =
        List(typeIdsSize) { idx ->
          val strIdx = reader.readIntAt(typeIdsOff + idx * 4)
          strings.getOrElse(strIdx) { "Ljava/lang/Object;" }
        }

      protos =
        List(protoIdsSize) { idx ->
          val base = protoIdsOff + idx * 12
          val retTypeIdx = reader.readIntAt(base + 4)
          val paramsOff = reader.readIntAt(base + 8)
          val retType = types.getOrElse(retTypeIdx) { "V" }
          val paramTypes =
            if (paramsOff > 0 && paramsOff + 4 <= bytes.size) {
              reader.seek(paramsOff)
              val count = reader.readInt().coerceIn(0, 255)
              List(count) { types.getOrElse(reader.readUShort()) { "Ljava/lang/Object;" } }
            } else emptyList()
          DexProto(retType, paramTypes)
        }

      fields =
        List(fieldIdsSize) { idx ->
          val base = fieldIdsOff + idx * 8
          val classIdx = reader.readUShortAt(base)
          val typeIdx = reader.readUShortAt(base + 2)
          val nameIdx = reader.readIntAt(base + 4)
          DexFieldRef(
            classType = types.getOrElse(classIdx) { "Ljava/lang/Object;" },
            type = types.getOrElse(typeIdx) { "Ljava/lang/Object;" },
            name = strings.getOrElse(nameIdx) { "field_$idx" },
          )
        }

      methods =
        List(methodIdsSize) { idx ->
          val base = methodIdsOff + idx * 8
          val classIdx = reader.readUShortAt(base)
          val protoIdx = reader.readUShortAt(base + 2)
          val nameIdx = reader.readIntAt(base + 4)
          DexMethodRef(
            classType = types.getOrElse(classIdx) { "Ljava/lang/Object;" },
            proto = protos.getOrElse(protoIdx) { DexProto("V", emptyList()) },
            name = strings.getOrElse(nameIdx) { "method_$idx" },
          )
        }

      classes =
        List(classDefsSize) { idx ->
          parseClassDef(reader, classDefsOff + idx * 32)
        }
    }
  }

  private fun parseClassDef(reader: BinaryReader, offset: Int): DexClassDef {
    reader.seek(offset)
    val classIdx = reader.readInt()
    val accessFlags = reader.readInt()
    val superclassIdx = reader.readInt()
    val interfacesOff = reader.readInt()
    val sourceFileIdx = reader.readInt()
    reader.readInt() // annotations_off
    val classDataOff = reader.readInt()
    val staticValuesOff = reader.readInt()

    val descriptor = types.getOrElse(classIdx) { "LUnknown;" }
    val superclass = if (superclassIdx >= 0) types.getOrNull(superclassIdx) else null
    val sourceFile = if (sourceFileIdx >= 0) strings.getOrNull(sourceFileIdx) else null

    val interfaces =
      if (interfacesOff > 0 && interfacesOff + 4 <= bytes.size) {
        reader.seek(interfacesOff)
        val count = reader.readInt().coerceIn(0, 256)
        List(count) { types.getOrElse(reader.readUShort()) { "Ljava/lang/Object;" } }
      } else emptyList()

    val staticValues =
      if (staticValuesOff > 0 && staticValuesOff < bytes.size) {
        parseEncodedArray(reader, staticValuesOff)
      } else emptyList()

    val staticFields = ArrayList<DexFieldDef>()
    val instanceFields = ArrayList<DexFieldDef>()
    val directMethods = ArrayList<DexMethodDef>()
    val virtualMethods = ArrayList<DexMethodDef>()

    if (classDataOff > 0 && classDataOff < bytes.size) {
      reader.seek(classDataOff)
      val staticFieldsSize = reader.readUleb128().coerceIn(0, 50_000)
      val instanceFieldsSize = reader.readUleb128().coerceIn(0, 50_000)
      val directMethodsSize = reader.readUleb128().coerceIn(0, 50_000)
      val virtualMethodsSize = reader.readUleb128().coerceIn(0, 50_000)

      var fieldIdx = 0
      for (i in 0 until staticFieldsSize) {
        fieldIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val ref = fields.getOrElse(fieldIdx) { DexFieldRef(descriptor, "Ljava/lang/Object;", "f$i") }
        staticFields.add(DexFieldDef(ref, flags, staticValues.getOrNull(i)))
      }

      fieldIdx = 0
      for (i in 0 until instanceFieldsSize) {
        fieldIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val ref = fields.getOrElse(fieldIdx) { DexFieldRef(descriptor, "Ljava/lang/Object;", "f$i") }
        instanceFields.add(DexFieldDef(ref, flags))
      }

      var methodIdx = 0
      for (i in 0 until directMethodsSize) {
        methodIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val codeOff = reader.readUleb128()
        val ref =
          methods.getOrElse(methodIdx) {
            DexMethodRef(descriptor, DexProto("V", emptyList()), "m$i")
          }
        val code = if (codeOff > 0) parseCodeItem(codeOff) else null
        directMethods.add(DexMethodDef(ref, flags, isDirect = true, code = code))
      }

      methodIdx = 0
      for (i in 0 until virtualMethodsSize) {
        methodIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val codeOff = reader.readUleb128()
        val ref =
          methods.getOrElse(methodIdx) {
            DexMethodRef(descriptor, DexProto("V", emptyList()), "m$i")
          }
        val code = if (codeOff > 0) parseCodeItem(codeOff) else null
        virtualMethods.add(DexMethodDef(ref, flags, isDirect = false, code = code))
      }
    }

    return DexClassDef(
      descriptor = descriptor,
      accessFlags = accessFlags,
      superclass = superclass,
      interfaces = interfaces,
      sourceFile = sourceFile,
      staticFields = staticFields,
      instanceFields = instanceFields,
      directMethods = directMethods,
      virtualMethods = virtualMethods,
    )
  }

  private fun parseEncodedArray(reader: BinaryReader, offset: Int): List<String?> {
    reader.seek(offset)
    val size = reader.readUleb128().coerceIn(0, 2000)
    return List(size) { readEncodedValue(reader) }
  }

  private fun readEncodedValue(reader: BinaryReader): String? {
    if (!reader.hasRemaining(1)) return null
    val header = reader.readUByte()
    val valueType = header and 0x1F
    val valueArg = (header shr 5) and 0x07

    fun readSigned(numBytes: Int): Long {
      var res = 0L
      for (i in 0 until numBytes) {
        res = res or ((reader.readUByte().toLong()) shl (i * 8))
      }
      val shift = (8 - numBytes) * 8
      return (res shl shift) shr shift
    }

    fun readUnsigned(numBytes: Int): Long {
      var res = 0L
      for (i in 0 until numBytes) {
        res = res or ((reader.readUByte().toLong()) shl (i * 8))
      }
      return res
    }

    return when (valueType) {
      0x00 -> readSigned(1).toString() // byte
      0x02 -> readSigned(valueArg + 1).toString() // short
      0x03 -> "'\\u%04x'".format(readUnsigned(valueArg + 1).toInt()) // char
      0x04 -> readSigned(valueArg + 1).toString() // int
      0x06 -> "${readSigned(valueArg + 1)}L" // long
      0x10 -> {
        val raw = (readUnsigned(valueArg + 1).toInt()) shl ((3 - valueArg) * 8)
        "${java.lang.Float.intBitsToFloat(raw)}f"
      }
      0x11 -> {
        val raw = (readUnsigned(valueArg + 1)) shl ((7 - valueArg) * 8)
        java.lang.Double.longBitsToDouble(raw).toString()
      }
      0x17 -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        val s = strings.getOrElse(idx) { "" }
        "\"${escapeJavaString(s)}\""
      }
      0x18 -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        "${DalvikOpcodes.simpleName(DalvikOpcodes.descriptorToJavaType(types.getOrElse(idx) { "Object" }))}.class"
      }
      0x19, 0x1B -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        fields.getOrNull(idx)?.let { "${DalvikOpcodes.simpleName(DalvikOpcodes.descriptorToJavaType(it.classType))}.${it.name}" }
      }
      0x1C -> {
        val count = reader.readUleb128().coerceIn(0, 64)
        repeat(count) { readEncodedValue(reader) }
        null
      }
      0x1D -> {
        reader.readUleb128() // type_idx
        val count = reader.readUleb128().coerceIn(0, 64)
        repeat(count) {
          reader.readUleb128() // name_idx
          readEncodedValue(reader)
        }
        null
      }
      0x1E -> "null"
      0x1F -> if (valueArg != 0) "true" else "false"
      else -> null
    }
  }

  private fun parseCodeItem(offset: Int): DexCodeItem? {
    if (offset <= 0 || offset + 16 > bytes.size) return null
    val reader = BinaryReader(bytes, offset)
    val registersSize = reader.readUShort()
    val insSize = reader.readUShort()
    val outsSize = reader.readUShort()
    val triesSize = reader.readUShort()
    reader.readInt() // debug_info_off
    val insnsSize = reader.readInt().coerceIn(0, 200_000)

    val insns = ShortArray(insnsSize) { reader.readShort() }

    val tries = ArrayList<DexTryItem>(triesSize)
    if (triesSize > 0) {
      if (insnsSize % 2 != 0) reader.readUShort() // padding
      val triesStart = reader.pos
      val handlersBase = triesStart + triesSize * 8

      for (t in 0 until triesSize) {
        reader.seek(triesStart + t * 8)
        val startAddr = reader.readInt()
        val insnCount = reader.readUShort()
        val handlerOff = reader.readUShort()
        val handlerList = ArrayList<Pair<String, Int>>()

        val handlerPos = handlersBase + handlerOff
        if (handlerPos < bytes.size) {
          reader.seek(handlerPos)
          val count = reader.readSleb128()
          val absCount = kotlin.math.abs(count).coerceIn(0, 64)
          for (h in 0 until absCount) {
            val typeIdx = reader.readUleb128()
            val addr = reader.readUleb128()
            handlerList.add(types.getOrElse(typeIdx) { "Ljava/lang/Throwable;" } to addr)
          }
          if (count <= 0) {
            val catchAllAddr = reader.readUleb128()
            handlerList.add("all" to catchAllAddr)
          }
        }
        tries.add(DexTryItem(startAddr, insnCount, handlerList))
      }
    }

    val decoded = decodeInstructions(insns)
    return DexCodeItem(registersSize, insSize, outsSize, tries, decoded)
  }

  private fun decodeInstructions(insns: ShortArray): List<DecodedInsn> {
    val result = ArrayList<DecodedInsn>(insns.size / 2 + 1)
    var pc = 0
    while (pc < insns.size) {
      val unit0 = insns[pc].toInt() and 0xFFFF
      val opcode = unit0 and 0xFF

      // Handle switch/array data payloads cleanly
      if (unit0 == 0x0100 || unit0 == 0x0200 || unit0 == 0x0300) {
        val payloadUnits =
          when (unit0) {
            0x0100 -> {
              val size = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 0
              4 + size * 2
            }
            0x0200 -> {
              val size = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 0
              2 + size * 4
            }
            0x0300 -> {
              val width = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 1
              val size =
                if (pc + 3 < insns.size) {
                  (insns[pc + 2].toInt() and 0xFFFF) or ((insns[pc + 3].toInt() and 0xFFFF) shl 16)
                } else 0
              4 + ((size * width + 1) / 2)
            }
            else -> 1
          }.coerceAtLeast(1)
        result.add(
          DecodedInsn(
            offset = pc,
            opcode = opcode,
            spec = OpcodeSpec(opcode, "payload", InsnFormat.FMT_10X),
            regs = intArrayOf(),
            isSwitchPayload = true,
            payloadComment = String.format("data payload 0x%04x (%d units)", unit0, payloadUnits),
          )
        )
        pc += payloadUnits
        continue
      }

      val spec = DalvikOpcodes.table[opcode]
      val width = spec.format.widthUnits
      if (pc + width > insns.size) break

      fun u(i: Int) = insns[pc + i].toInt() and 0xFFFF
      fun s(i: Int) = insns[pc + i].toInt()
      fun hiByte(v: Int) = (v shr 8) and 0xFF

      val insn =
        when (spec.format) {
          InsnFormat.FMT_10X -> DecodedInsn(pc, opcode, spec, intArrayOf())
          InsnFormat.FMT_12X -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b))
          }
          InsnFormat.FMT_11N -> {
            val a = (unit0 shr 8) and 0x0F
            val b = ((unit0 shr 12) and 0x0F).let { if (it >= 8) it - 16 else it }
            DecodedInsn(pc, opcode, spec, intArrayOf(a), literal = b.toLong())
          }
          InsnFormat.FMT_11X -> {
            val a = hiByte(unit0)
            DecodedInsn(pc, opcode, spec, intArrayOf(a))
          }
          InsnFormat.FMT_10T -> {
            val off = (unit0 shr 8).toByte().toInt()
            DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + off)
          }
          InsnFormat.FMT_20T -> {
            val off = s(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + off)
          }
          InsnFormat.FMT_22X -> {
            val a = hiByte(unit0)
            val b = u(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b))
          }
          InsnFormat.FMT_21T -> {
            val a = hiByte(unit0)
            val off = s(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(a), targetOffset = pc + off)
          }
          InsnFormat.FMT_21S -> {
            val a = hiByte(unit0)
            val lit = s(1).toLong()
            DecodedInsn(pc, opcode, spec, intArrayOf(a), literal = lit)
          }
          InsnFormat.FMT_21H -> {
            val a = hiByte(unit0)
            val raw = s(1).toLong()
            val lit = if (opcode == 0x15) raw shl 16 else raw shl 48
            DecodedInsn(pc, opcode, spec, intArrayOf(a), literal = lit)
          }
          InsnFormat.FMT_21C -> {
            val a = hiByte(unit0)
            val idx = u(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(a), refIndex = idx)
          }
          InsnFormat.FMT_23X -> {
            val a = hiByte(unit0)
            val u1 = u(1)
            val b = u1 and 0xFF
            val c = (u1 shr 8) and 0xFF
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b, c))
          }
          InsnFormat.FMT_22B -> {
            val a = hiByte(unit0)
            val u1 = u(1)
            val b = u1 and 0xFF
            val lit = ((u1 shr 8) and 0xFF).toByte().toLong()
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), literal = lit)
          }
          InsnFormat.FMT_22T -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            val off = s(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), targetOffset = pc + off)
          }
          InsnFormat.FMT_22S -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            val lit = s(1).toLong()
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), literal = lit)
          }
          InsnFormat.FMT_22C -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            val idx = u(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), refIndex = idx)
          }
          InsnFormat.FMT_30T -> {
            val off = u(1) or (s(2) shl 16)
            DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + off)
          }
          InsnFormat.FMT_32X -> {
            val a = u(1)
            val b = u(2)
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b))
          }
          InsnFormat.FMT_31I -> {
            val a = hiByte(unit0)
            val lit = (u(1) or (s(2) shl 16)).toLong()
            DecodedInsn(pc, opcode, spec, intArrayOf(a), literal = lit)
          }
          InsnFormat.FMT_31T -> {
            val a = hiByte(unit0)
            val off = u(1) or (s(2) shl 16)
            DecodedInsn(pc, opcode, spec, intArrayOf(a), targetOffset = pc + off)
          }
          InsnFormat.FMT_31C -> {
            val a = hiByte(unit0)
            val idx = u(1) or (s(2) shl 16)
            DecodedInsn(pc, opcode, spec, intArrayOf(a), refIndex = idx)
          }
          InsnFormat.FMT_35C, InsnFormat.FMT_45CC -> {
            val count = (unit0 shr 12) and 0x0F
            val idx = u(1)
            val u2 = u(2)
            val g = (unit0 shr 8) and 0x0F
            val allRegs = intArrayOf(u2 and 0x0F, (u2 shr 4) and 0x0F, (u2 shr 8) and 0x0F, (u2 shr 12) and 0x0F, g)
            val regs = IntArray(count.coerceIn(0, 5)) { allRegs[it] }
            DecodedInsn(pc, opcode, spec, regs, refIndex = idx)
          }
          InsnFormat.FMT_3RC, InsnFormat.FMT_4RCC -> {
            val count = hiByte(unit0)
            val idx = u(1)
            val startReg = u(2)
            val regs = IntArray(count.coerceIn(0, 255)) { startReg + it }
            DecodedInsn(pc, opcode, spec, regs, refIndex = idx)
          }
          InsnFormat.FMT_51L -> {
            val a = hiByte(unit0)
            val lit =
              u(1).toLong() or
                (u(2).toLong() shl 16) or
                (u(3).toLong() shl 32) or
                (u(4).toLong() shl 48)
            DecodedInsn(pc, opcode, spec, intArrayOf(a), literal = lit)
          }
        }

      result.add(insn)
      pc += width
    }
    return result
  }

  companion object {
    fun escapeJavaString(s: String): String {
      val sb = StringBuilder(s.length)
      for (c in s) {
        when (c) {
          '\\' -> sb.append("\\\\")
          '"' -> sb.append("\\\"")
          '\n' -> sb.append("\\n")
          '\r' -> sb.append("\\r")
          '\t' -> sb.append("\\t")
          else -> if (c.code < 32) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
      }
      return sb.toString()
    }
  }
}
