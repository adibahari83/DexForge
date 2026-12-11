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

internal class DexFileParser(private val source: ByteSource) : java.io.Closeable {
  constructor(bytes: ByteArray) : this(ByteArraySource(bytes))

  val isValid: Boolean
  val classCount: Int

  private val stringIdsSize: Int
  private val stringIdsOff: Int
  private val typeIdsSize: Int
  private val typeIdsOff: Int
  private val protoIdsSize: Int
  private val protoIdsOff: Int
  private val fieldIdsSize: Int
  private val fieldIdsOff: Int
  private val methodIdsSize: Int
  private val methodIdsOff: Int
  private val classDefsOff: Int

  // Fixed-size direct-mapped string cache (4096 slots) keeps memory constant regardless of DEX size
  private val cacheKeys = IntArray(4096) { -1 }
  private val cacheVals = arrayOfNulls<String>(4096)

  init {
    val reader = BinaryReader(source)
    val magic = if (source.size >= 112) reader.readFixedAscii(8) else ""
    isValid = magic.startsWith("dex\n")

    if (!isValid) {
      stringIdsSize = 0
      stringIdsOff = 0
      typeIdsSize = 0
      typeIdsOff = 0
      protoIdsSize = 0
      protoIdsOff = 0
      fieldIdsSize = 0
      fieldIdsOff = 0
      methodIdsSize = 0
      methodIdsOff = 0
      classCount = 0
      classDefsOff = 0
    } else {
      reader.seek(56)
      stringIdsSize = reader.readInt().coerceIn(0, 1_000_000)
      stringIdsOff = reader.readInt()
      typeIdsSize = reader.readInt().coerceIn(0, 500_000)
      typeIdsOff = reader.readInt()
      protoIdsSize = reader.readInt().coerceIn(0, 500_000)
      protoIdsOff = reader.readInt()
      fieldIdsSize = reader.readInt().coerceIn(0, 500_000)
      fieldIdsOff = reader.readInt()
      methodIdsSize = reader.readInt().coerceIn(0, 500_000)
      methodIdsOff = reader.readInt()
      classCount = reader.readInt().coerceIn(0, 200_000)
      classDefsOff = reader.readInt()
    }
  }

  override fun close() {
    source.close()
  }

  fun getString(idx: Int): String {
    if (idx < 0 || idx >= stringIdsSize) return ""
    val slot = idx and 4095
    if (cacheKeys[slot] == idx) {
      cacheVals[slot]?.let { return it }
    }
    val reader = BinaryReader(source)
    val dataOff = reader.readIntAt(stringIdsOff + idx * 4)
    val decoded =
      if (dataOff > 0 && dataOff < source.size) {
        reader.seek(dataOff)
        reader.readMutf8String()
      } else ""
    cacheKeys[slot] = idx
    cacheVals[slot] = decoded
    return decoded
  }

  fun getType(idx: Int): String {
    if (idx < 0 || idx >= typeIdsSize) return "Ljava/lang/Object;"
    val strIdx = BinaryReader(source).readIntAt(typeIdsOff + idx * 4)
    return getString(strIdx).ifEmpty { "Ljava/lang/Object;" }
  }

  fun getProto(idx: Int): DexProto {
    if (idx < 0 || idx >= protoIdsSize) return DexProto("V", emptyList())
    val reader = BinaryReader(source)
    val base = protoIdsOff + idx * 12
    val retTypeIdx = reader.readIntAt(base + 4)
    val paramsOff = reader.readIntAt(base + 8)
    val retType = getType(retTypeIdx)
    val paramTypes =
      if (paramsOff > 0 && paramsOff + 4 <= source.size) {
        reader.seek(paramsOff)
        val count = reader.readInt().coerceIn(0, 255)
        List(count) { getType(reader.readUShort()) }
      } else emptyList()
    return DexProto(retType, paramTypes)
  }

  fun getFieldRef(idx: Int): DexFieldRef? {
    if (idx < 0 || idx >= fieldIdsSize) return null
    val reader = BinaryReader(source)
    val base = fieldIdsOff + idx * 8
    val classIdx = reader.readUShortAt(base)
    val typeIdx = reader.readUShortAt(base + 2)
    val nameIdx = reader.readIntAt(base + 4)
    return DexFieldRef(
      classType = getType(classIdx),
      type = getType(typeIdx),
      name = getString(nameIdx).ifEmpty { "field_$idx" },
    )
  }

  fun getMethodRef(idx: Int): DexMethodRef? {
    if (idx < 0 || idx >= methodIdsSize) return null
    val reader = BinaryReader(source)
    val base = methodIdsOff + idx * 8
    val classIdx = reader.readUShortAt(base)
    val protoIdx = reader.readUShortAt(base + 2)
    val nameIdx = reader.readIntAt(base + 4)
    return DexMethodRef(
      classType = getType(classIdx),
      proto = getProto(protoIdx),
      name = getString(nameIdx).ifEmpty { "method_$idx" },
    )
  }

  /**
   * Streams classes one at a time so large multi-dex APKs never hold all decoded instructions in RAM.
   */
  inline fun forEachClass(action: (index: Int, classDef: DexClassDef) -> Unit) {
    if (!isValid) return
    val reader = BinaryReader(source)
    for (idx in 0 until classCount) {
      val off = classDefsOff + idx * 32
      if (off + 32 > source.size) break
      action(idx, parseClassDef(reader, off))
    }
  }

  fun readAllClasses(): List<DexClassDef> {
    val out = ArrayList<DexClassDef>(classCount)
    forEachClass { _, cls -> out.add(cls) }
    return out
  }

  fun parseClassDef(reader: BinaryReader, offset: Int): DexClassDef {
    reader.seek(offset)
    val classIdx = reader.readInt()
    val accessFlags = reader.readInt()
    val superclassIdx = reader.readInt()
    val interfacesOff = reader.readInt()
    val sourceFileIdx = reader.readInt()
    reader.readInt() // annotations_off
    val classDataOff = reader.readInt()
    val staticValuesOff = reader.readInt()

    val descriptor = getType(classIdx)
    val superclass = if (superclassIdx >= 0) getType(superclassIdx) else null
    val sourceFile = if (sourceFileIdx >= 0) getString(sourceFileIdx).ifEmpty { null } else null

    val interfaces =
      if (interfacesOff > 0 && interfacesOff + 4 <= source.size) {
        reader.seek(interfacesOff)
        val count = reader.readInt().coerceIn(0, 256)
        List(count) { getType(reader.readUShort()) }
      } else emptyList()

    val staticValues =
      if (staticValuesOff > 0 && staticValuesOff < source.size) {
        parseEncodedArray(reader, staticValuesOff)
      } else emptyList()

    val staticFields = ArrayList<DexFieldDef>()
    val instanceFields = ArrayList<DexFieldDef>()
    val directMethods = ArrayList<DexMethodDef>()
    val virtualMethods = ArrayList<DexMethodDef>()

    if (classDataOff > 0 && classDataOff < source.size) {
      reader.seek(classDataOff)
      val staticFieldsSize = reader.readUleb128().coerceIn(0, 50_000)
      val instanceFieldsSize = reader.readUleb128().coerceIn(0, 50_000)
      val directMethodsSize = reader.readUleb128().coerceIn(0, 50_000)
      val virtualMethodsSize = reader.readUleb128().coerceIn(0, 50_000)

      var fieldIdx = 0
      for (i in 0 until staticFieldsSize) {
        fieldIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val ref = getFieldRef(fieldIdx) ?: DexFieldRef(descriptor, "Ljava/lang/Object;", "f$i")
        staticFields.add(DexFieldDef(ref, flags, staticValues.getOrNull(i)))
      }

      fieldIdx = 0
      for (i in 0 until instanceFieldsSize) {
        fieldIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val ref = getFieldRef(fieldIdx) ?: DexFieldRef(descriptor, "Ljava/lang/Object;", "f$i")
        instanceFields.add(DexFieldDef(ref, flags))
      }

      var methodIdx = 0
      for (i in 0 until directMethodsSize) {
        methodIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val codeOff = reader.readUleb128()
        val ref = getMethodRef(methodIdx) ?: DexMethodRef(descriptor, DexProto("V", emptyList()), "m$i")
        val code = if (codeOff > 0) parseCodeItem(codeOff) else null
        directMethods.add(DexMethodDef(ref, flags, isDirect = true, code = code))
      }

      methodIdx = 0
      for (i in 0 until virtualMethodsSize) {
        methodIdx += reader.readUleb128()
        val flags = reader.readUleb128()
        val codeOff = reader.readUleb128()
        val ref = getMethodRef(methodIdx) ?: DexMethodRef(descriptor, DexProto("V", emptyList()), "m$i")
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
    return List(size) { readEncodedValue(reader, 0) }
  }

  private fun readEncodedValue(reader: BinaryReader, depth: Int): String? {
    if (!reader.hasRemaining(1) || depth > 8) return null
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
      0x00 -> readSigned(1).toString()
      0x02 -> readSigned(valueArg + 1).toString()
      0x03 -> "'\\u%04x'".format(readUnsigned(valueArg + 1).toInt())
      0x04 -> readSigned(valueArg + 1).toString()
      0x06 -> "${readSigned(valueArg + 1)}L"
      0x10 -> {
        val raw = (readUnsigned(valueArg + 1).toInt()) shl ((3 - valueArg).coerceAtLeast(0) * 8)
        "${java.lang.Float.intBitsToFloat(raw)}f"
      }
      0x11 -> {
        val raw = (readUnsigned(valueArg + 1)) shl ((7 - valueArg).coerceAtLeast(0) * 8)
        java.lang.Double.longBitsToDouble(raw).toString()
      }
      0x17 -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        "\"${escapeJavaString(getString(idx))}\""
      }
      0x18 -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        "${DalvikOpcodes.simpleName(DalvikOpcodes.descriptorToJavaType(getType(idx)))}.class"
      }
      0x19, 0x1B -> {
        val idx = readUnsigned(valueArg + 1).toInt()
        getFieldRef(idx)?.let { "${DalvikOpcodes.simpleName(DalvikOpcodes.descriptorToJavaType(it.classType))}.${it.name}" }
      }
      0x1C -> {
        val count = reader.readUleb128().coerceIn(0, 64)
        repeat(count) { readEncodedValue(reader, depth + 1) }
        null
      }
      0x1D -> {
        reader.readUleb128()
        val count = reader.readUleb128().coerceIn(0, 64)
        repeat(count) {
          reader.readUleb128()
          readEncodedValue(reader, depth + 1)
        }
        null
      }
      0x1E -> "null"
      0x1F -> if (valueArg != 0) "true" else "false"
      else -> null
    }
  }

  private fun parseCodeItem(offset: Int): DexCodeItem? {
    if (offset <= 0 || offset + 16 > source.size) return null
    val reader = BinaryReader(source, offset)
    val registersSize = reader.readUShort()
    val insSize = reader.readUShort()
    val outsSize = reader.readUShort()
    val triesSize = reader.readUShort()
    reader.readInt() // debug_info_off
    val maxInsns = ((source.size - reader.pos) / 2).coerceIn(0, 200_000)
    val insnsSize = reader.readInt().coerceIn(0, maxInsns)

    val insns = ShortArray(insnsSize) { reader.readShort() }

    val tries = ArrayList<DexTryItem>(triesSize.coerceIn(0, 1024))
    if (triesSize > 0) {
      if (insnsSize % 2 != 0) reader.readUShort() // padding
      val triesStart = reader.pos
      val handlersBase = triesStart + triesSize * 8

      for (t in 0 until triesSize.coerceIn(0, 1024)) {
        if (triesStart + t * 8 + 8 > source.size) break
        reader.seek(triesStart + t * 8)
        val startAddr = reader.readInt()
        val insnCount = reader.readUShort()
        val handlerOff = reader.readUShort()
        val handlerList = ArrayList<Pair<String, Int>>()

        val handlerPos = handlersBase + handlerOff
        if (handlerPos in 0 until source.size) {
          reader.seek(handlerPos)
          val count = reader.readSleb128()
          val absCount = kotlin.math.abs(count).coerceIn(0, 64)
          for (h in 0 until absCount) {
            val typeIdx = reader.readUleb128()
            val addr = reader.readUleb128()
            handlerList.add(getType(typeIdx) to addr)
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

      if (unit0 == 0x0100 || unit0 == 0x0200 || unit0 == 0x0300) {
        val rawUnits: Long =
          when (unit0) {
            0x0100 -> {
              val size = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 0
              4L + size.toLong() * 2L
            }
            0x0200 -> {
              val size = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 0
              2L + size.toLong() * 4L
            }
            0x0300 -> {
              val width = if (pc + 1 < insns.size) insns[pc + 1].toInt() and 0xFFFF else 1
              val size =
                if (pc + 3 < insns.size) {
                  (insns[pc + 2].toInt() and 0xFFFF).toLong() or ((insns[pc + 3].toInt() and 0xFFFF).toLong() shl 16)
                } else 0L
              4L + ((size * width.toLong() + 1L) / 2L)
            }
            else -> 1L
          }
        val payloadUnits = rawUnits.coerceIn(1L, (insns.size - pc).toLong().coerceAtLeast(1L)).toInt()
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
          InsnFormat.FMT_11X -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)))
          InsnFormat.FMT_10T -> {
            val off = (unit0 shr 8).toByte().toInt()
            DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + off)
          }
          InsnFormat.FMT_20T -> DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + s(1))
          InsnFormat.FMT_22X -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0), u(1)))
          InsnFormat.FMT_21T -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), targetOffset = pc + s(1))
          InsnFormat.FMT_21S -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), literal = s(1).toLong())
          InsnFormat.FMT_21H -> {
            val raw = s(1).toLong()
            val lit = if (opcode == 0x15) raw shl 16 else raw shl 48
            DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), literal = lit)
          }
          InsnFormat.FMT_21C -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), refIndex = u(1))
          InsnFormat.FMT_23X -> {
            val u1 = u(1)
            DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0), u1 and 0xFF, (u1 shr 8) and 0xFF))
          }
          InsnFormat.FMT_22B -> {
            val u1 = u(1)
            val lit = ((u1 shr 8) and 0xFF).toByte().toLong()
            DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0), u1 and 0xFF), literal = lit)
          }
          InsnFormat.FMT_22T -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), targetOffset = pc + s(1))
          }
          InsnFormat.FMT_22S -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), literal = s(1).toLong())
          }
          InsnFormat.FMT_22C -> {
            val a = (unit0 shr 8) and 0x0F
            val b = (unit0 shr 12) and 0x0F
            DecodedInsn(pc, opcode, spec, intArrayOf(a, b), refIndex = u(1))
          }
          InsnFormat.FMT_30T -> DecodedInsn(pc, opcode, spec, intArrayOf(), targetOffset = pc + (u(1) or (s(2) shl 16)))
          InsnFormat.FMT_32X -> DecodedInsn(pc, opcode, spec, intArrayOf(u(1), u(2)))
          InsnFormat.FMT_31I -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), literal = (u(1) or (s(2) shl 16)).toLong())
          InsnFormat.FMT_31T -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), targetOffset = pc + (u(1) or (s(2) shl 16)))
          InsnFormat.FMT_31C -> DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), refIndex = u(1) or (s(2) shl 16))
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
            val lit =
              u(1).toLong() or
                (u(2).toLong() shl 16) or
                (u(3).toLong() shl 32) or
                (u(4).toLong() shl 48)
            DecodedInsn(pc, opcode, spec, intArrayOf(hiByte(unit0)), literal = lit)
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
