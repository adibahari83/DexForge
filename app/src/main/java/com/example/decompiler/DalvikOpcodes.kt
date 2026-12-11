package com.example.decompiler

internal enum class InsnFormat(val widthUnits: Int) {
  FMT_10X(1),
  FMT_12X(1),
  FMT_11N(1),
  FMT_11X(1),
  FMT_10T(1),
  FMT_20T(2),
  FMT_22X(2),
  FMT_21T(2),
  FMT_21S(2),
  FMT_21H(2),
  FMT_21C(2),
  FMT_23X(2),
  FMT_22B(2),
  FMT_22T(2),
  FMT_22S(2),
  FMT_22C(2),
  FMT_30T(3),
  FMT_32X(3),
  FMT_31I(3),
  FMT_31T(3),
  FMT_31C(3),
  FMT_35C(3),
  FMT_3RC(3),
  FMT_45CC(4),
  FMT_4RCC(4),
  FMT_51L(5),
}

internal enum class RefKind {
  NONE,
  STRING,
  TYPE,
  FIELD,
  METHOD,
  CALL_SITE,
  METHOD_HANDLE,
  PROTO,
}

internal data class OpcodeSpec(
  val opcode: Int,
  val name: String,
  val format: InsnFormat,
  val refKind: RefKind = RefKind.NONE,
)

internal object DalvikOpcodes {
  val table: Array<OpcodeSpec> = Array(256) { op ->
    OpcodeSpec(op, String.format("unused_%02x", op), InsnFormat.FMT_10X)
  }

  init {
    fun reg(op: Int, name: String, fmt: InsnFormat, ref: RefKind = RefKind.NONE) {
      table[op] = OpcodeSpec(op, name, fmt, ref)
    }

    reg(0x00, "nop", InsnFormat.FMT_10X)
    reg(0x01, "move", InsnFormat.FMT_12X)
    reg(0x02, "move/from16", InsnFormat.FMT_22X)
    reg(0x03, "move/16", InsnFormat.FMT_32X)
    reg(0x04, "move-wide", InsnFormat.FMT_12X)
    reg(0x05, "move-wide/from16", InsnFormat.FMT_22X)
    reg(0x06, "move-wide/16", InsnFormat.FMT_32X)
    reg(0x07, "move-object", InsnFormat.FMT_12X)
    reg(0x08, "move-object/from16", InsnFormat.FMT_22X)
    reg(0x09, "move-object/16", InsnFormat.FMT_32X)
    reg(0x0a, "move-result", InsnFormat.FMT_11X)
    reg(0x0b, "move-result-wide", InsnFormat.FMT_11X)
    reg(0x0c, "move-result-object", InsnFormat.FMT_11X)
    reg(0x0d, "move-exception", InsnFormat.FMT_11X)
    reg(0x0e, "return-void", InsnFormat.FMT_10X)
    reg(0x0f, "return", InsnFormat.FMT_11X)
    reg(0x10, "return-wide", InsnFormat.FMT_11X)
    reg(0x11, "return-object", InsnFormat.FMT_11X)
    reg(0x12, "const/4", InsnFormat.FMT_11N)
    reg(0x13, "const/16", InsnFormat.FMT_21S)
    reg(0x14, "const", InsnFormat.FMT_31I)
    reg(0x15, "const/high16", InsnFormat.FMT_21H)
    reg(0x16, "const-wide/16", InsnFormat.FMT_21S)
    reg(0x17, "const-wide/32", InsnFormat.FMT_31I)
    reg(0x18, "const-wide", InsnFormat.FMT_51L)
    reg(0x19, "const-wide/high16", InsnFormat.FMT_21H)
    reg(0x1a, "const-string", InsnFormat.FMT_21C, RefKind.STRING)
    reg(0x1b, "const-string/jumbo", InsnFormat.FMT_31C, RefKind.STRING)
    reg(0x1c, "const-class", InsnFormat.FMT_21C, RefKind.TYPE)
    reg(0x1d, "monitor-enter", InsnFormat.FMT_11X)
    reg(0x1e, "monitor-exit", InsnFormat.FMT_11X)
    reg(0x1f, "check-cast", InsnFormat.FMT_21C, RefKind.TYPE)
    reg(0x20, "instance-of", InsnFormat.FMT_22C, RefKind.TYPE)
    reg(0x21, "array-length", InsnFormat.FMT_12X)
    reg(0x22, "new-instance", InsnFormat.FMT_21C, RefKind.TYPE)
    reg(0x23, "new-array", InsnFormat.FMT_22C, RefKind.TYPE)
    reg(0x24, "filled-new-array", InsnFormat.FMT_35C, RefKind.TYPE)
    reg(0x25, "filled-new-array/range", InsnFormat.FMT_3RC, RefKind.TYPE)
    reg(0x26, "fill-array-data", InsnFormat.FMT_31T)
    reg(0x27, "throw", InsnFormat.FMT_11X)
    reg(0x28, "goto", InsnFormat.FMT_10T)
    reg(0x29, "goto/16", InsnFormat.FMT_20T)
    reg(0x2a, "goto/32", InsnFormat.FMT_30T)
    reg(0x2b, "packed-switch", InsnFormat.FMT_31T)
    reg(0x2c, "sparse-switch", InsnFormat.FMT_31T)
    reg(0x2d, "cmpl-float", InsnFormat.FMT_23X)
    reg(0x2e, "cmpg-float", InsnFormat.FMT_23X)
    reg(0x2f, "cmpl-double", InsnFormat.FMT_23X)
    reg(0x30, "cmpg-double", InsnFormat.FMT_23X)
    reg(0x31, "cmp-long", InsnFormat.FMT_23X)
    reg(0x32, "if-eq", InsnFormat.FMT_22T)
    reg(0x33, "if-ne", InsnFormat.FMT_22T)
    reg(0x34, "if-lt", InsnFormat.FMT_22T)
    reg(0x35, "if-ge", InsnFormat.FMT_22T)
    reg(0x36, "if-gt", InsnFormat.FMT_22T)
    reg(0x37, "if-le", InsnFormat.FMT_22T)
    reg(0x38, "if-eqz", InsnFormat.FMT_21T)
    reg(0x39, "if-nez", InsnFormat.FMT_21T)
    reg(0x3a, "if-ltz", InsnFormat.FMT_21T)
    reg(0x3b, "if-gez", InsnFormat.FMT_21T)
    reg(0x3c, "if-gtz", InsnFormat.FMT_21T)
    reg(0x3d, "if-lez", InsnFormat.FMT_21T)

    val arrayOps = listOf(
      "aget", "aget-wide", "aget-object", "aget-boolean", "aget-byte", "aget-char", "aget-short",
      "aput", "aput-wide", "aput-object", "aput-boolean", "aput-byte", "aput-char", "aput-short",
    )
    arrayOps.forEachIndexed { idx, name -> reg(0x44 + idx, name, InsnFormat.FMT_23X) }

    val instFieldOps = listOf(
      "iget", "iget-wide", "iget-object", "iget-boolean", "iget-byte", "iget-char", "iget-short",
      "iput", "iput-wide", "iput-object", "iput-boolean", "iput-byte", "iput-char", "iput-short",
    )
    instFieldOps.forEachIndexed { idx, name ->
      reg(0x52 + idx, name, InsnFormat.FMT_22C, RefKind.FIELD)
    }

    val staticFieldOps = listOf(
      "sget", "sget-wide", "sget-object", "sget-boolean", "sget-byte", "sget-char", "sget-short",
      "sput", "sput-wide", "sput-object", "sput-boolean", "sput-byte", "sput-char", "sput-short",
    )
    staticFieldOps.forEachIndexed { idx, name ->
      reg(0x60 + idx, name, InsnFormat.FMT_21C, RefKind.FIELD)
    }

    reg(0x6e, "invoke-virtual", InsnFormat.FMT_35C, RefKind.METHOD)
    reg(0x6f, "invoke-super", InsnFormat.FMT_35C, RefKind.METHOD)
    reg(0x70, "invoke-direct", InsnFormat.FMT_35C, RefKind.METHOD)
    reg(0x71, "invoke-static", InsnFormat.FMT_35C, RefKind.METHOD)
    reg(0x72, "invoke-interface", InsnFormat.FMT_35C, RefKind.METHOD)

    reg(0x74, "invoke-virtual/range", InsnFormat.FMT_3RC, RefKind.METHOD)
    reg(0x75, "invoke-super/range", InsnFormat.FMT_3RC, RefKind.METHOD)
    reg(0x76, "invoke-direct/range", InsnFormat.FMT_3RC, RefKind.METHOD)
    reg(0x77, "invoke-static/range", InsnFormat.FMT_3RC, RefKind.METHOD)
    reg(0x78, "invoke-interface/range", InsnFormat.FMT_3RC, RefKind.METHOD)

    val unaryOps = listOf(
      "neg-int", "not-int", "neg-long", "not-long", "neg-float", "neg-double",
      "int-to-long", "int-to-float", "int-to-double", "long-to-int", "long-to-float",
      "long-to-double", "float-to-int", "float-to-long", "float-to-double",
      "double-to-int", "double-to-long", "double-to-float", "int-to-byte",
      "int-to-char", "int-to-short",
    )
    unaryOps.forEachIndexed { idx, name -> reg(0x7b + idx, name, InsnFormat.FMT_12X) }

    val binOps = listOf(
      "add-int", "sub-int", "mul-int", "div-int", "rem-int", "and-int", "or-int", "xor-int",
      "shl-int", "shr-int", "ushr-int",
      "add-long", "sub-long", "mul-long", "div-long", "rem-long", "and-long", "or-long", "xor-long",
      "shl-long", "shr-long", "ushr-long",
      "add-float", "sub-float", "mul-float", "div-float", "rem-float",
      "add-double", "sub-double", "mul-double", "div-double", "rem-double",
    )
    binOps.forEachIndexed { idx, name -> reg(0x90 + idx, name, InsnFormat.FMT_23X) }
    binOps.forEachIndexed { idx, name -> reg(0xb0 + idx, "$name/2addr", InsnFormat.FMT_12X) }

    val lit16Ops = listOf(
      "add-int/lit16", "rsub-int", "mul-int/lit16", "div-int/lit16",
      "rem-int/lit16", "and-int/lit16", "or-int/lit16", "xor-int/lit16",
    )
    lit16Ops.forEachIndexed { idx, name -> reg(0xd0 + idx, name, InsnFormat.FMT_22S) }

    val lit8Ops = listOf(
      "add-int/lit8", "rsub-int/lit8", "mul-int/lit8", "div-int/lit8",
      "rem-int/lit8", "and-int/lit8", "or-int/lit8", "xor-int/lit8",
      "shl-int/lit8", "shr-int/lit8", "ushr-int/lit8",
    )
    lit8Ops.forEachIndexed { idx, name -> reg(0xd8 + idx, name, InsnFormat.FMT_22B) }

    reg(0xfa, "invoke-polymorphic", InsnFormat.FMT_45CC, RefKind.METHOD)
    reg(0xfb, "invoke-polymorphic/range", InsnFormat.FMT_4RCC, RefKind.METHOD)
    reg(0xfc, "invoke-custom", InsnFormat.FMT_35C, RefKind.CALL_SITE)
    reg(0xfd, "invoke-custom/range", InsnFormat.FMT_3RC, RefKind.CALL_SITE)
    reg(0xfe, "const-method-handle", InsnFormat.FMT_21C, RefKind.METHOD_HANDLE)
    reg(0xff, "const-method-type", InsnFormat.FMT_21C, RefKind.PROTO)
  }

  fun descriptorToJavaType(desc: String): String {
    if (desc.isEmpty()) return "Object"
    var dims = 0
    var idx = 0
    while (idx < desc.length && desc[idx] == '[') {
      dims++
      idx++
    }
    val base =
      when (desc.getOrNull(idx)) {
        'V' -> "void"
        'Z' -> "boolean"
        'B' -> "byte"
        'S' -> "short"
        'C' -> "char"
        'I' -> "int"
        'J' -> "long"
        'F' -> "float"
        'D' -> "double"
        'L' -> desc.substring(idx + 1).removeSuffix(";").replace('/', '.').replace('$', '.')
        else -> desc
      }
    return base + "[]".repeat(dims)
  }

  fun simpleName(javaType: String): String {
    val noArray = javaType.removeSuffix("[]")
    val idx = noArray.lastIndexOf('.')
    val base = if (idx >= 0) noArray.substring(idx + 1) else noArray
    val suffix = javaType.substring(noArray.length)
    return base + suffix
  }

  fun packageOfDescriptor(desc: String): String {
    val clean = desc.removePrefix("L").removeSuffix(";")
    val lastSlash = clean.lastIndexOf('/')
    return if (lastSlash > 0) clean.substring(0, lastSlash).replace('/', '.') else ""
  }

  fun classPathOfDescriptor(desc: String): String {
    return desc.removePrefix("L").removeSuffix(";")
  }

  fun accessFlagsToJava(flags: Int, isClass: Boolean = false, isMethod: Boolean = false): String {
    val parts = ArrayList<String>()
    if ((flags and 0x0001) != 0) parts.add("public")
    if ((flags and 0x0002) != 0) parts.add("private")
    if ((flags and 0x0004) != 0) parts.add("protected")
    if ((flags and 0x0008) != 0 && !isClass) parts.add("static")
    if ((flags and 0x0008) != 0 && isClass) parts.add("static")
    if ((flags and 0x0010) != 0 && (flags and 0x4000) == 0 && (flags and 0x0200) == 0) {
      parts.add("final")
    }
    if (isMethod && (flags and 0x0020) != 0) parts.add("synchronized")
    if (!isMethod && (flags and 0x0040) != 0) parts.add("volatile")
    if (!isMethod && (flags and 0x0080) != 0) parts.add("transient")
    if (isMethod && (flags and 0x0100) != 0) parts.add("native")
    if ((flags and 0x0400) != 0 && (flags and 0x0200) == 0) parts.add("abstract")
    return parts.joinToString(" ")
  }

  fun accessFlagsToSmali(flags: Int): String {
    val parts = ArrayList<String>()
    if ((flags and 0x0001) != 0) parts.add("public")
    if ((flags and 0x0002) != 0) parts.add("private")
    if ((flags and 0x0004) != 0) parts.add("protected")
    if ((flags and 0x0008) != 0) parts.add("static")
    if ((flags and 0x0010) != 0) parts.add("final")
    if ((flags and 0x0020) != 0) parts.add("synchronized")
    if ((flags and 0x0200) != 0) parts.add("interface")
    if ((flags and 0x0400) != 0) parts.add("abstract")
    if ((flags and 0x1000) != 0) parts.add("synthetic")
    if ((flags and 0x4000) != 0) parts.add("enum")
    if ((flags and 0x10000) != 0) parts.add("constructor")
    return parts.joinToString(" ")
  }
}
