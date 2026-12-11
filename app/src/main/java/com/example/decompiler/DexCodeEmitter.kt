package com.example.decompiler

internal object DexCodeEmitter {

  fun emitSmali(classDef: DexClassDef, dex: DexFileParser): String {
    val sb = StringBuilder(2048)
    val flags = DalvikOpcodes.accessFlagsToSmali(classDef.accessFlags)
    sb.append(".class ").append(if (flags.isNotEmpty()) "$flags " else "").append(classDef.descriptor).append('\n')
    if (!classDef.superclass.isNullOrEmpty()) {
      sb.append(".super ").append(classDef.superclass).append('\n')
    }
    if (!classDef.sourceFile.isNullOrEmpty()) {
      sb.append(".source \"").append(DexFileParser.escapeJavaString(classDef.sourceFile)).append("\"\n")
    }
    for (iface in classDef.interfaces) {
      sb.append(".implements ").append(iface).append('\n')
    }

    if (classDef.staticFields.isNotEmpty() || classDef.instanceFields.isNotEmpty()) {
      sb.append("\n# fields\n")
      for (f in classDef.staticFields + classDef.instanceFields) {
        val fFlags = DalvikOpcodes.accessFlagsToSmali(f.accessFlags)
        sb.append(".field ").append(if (fFlags.isNotEmpty()) "$fFlags " else "")
          .append(f.ref.name).append(':').append(f.ref.type)
        if (!f.initialValue.isNullOrEmpty()) {
          sb.append(" = ").append(f.initialValue)
        }
        sb.append('\n')
      }
    }

    val allMethods = classDef.directMethods + classDef.virtualMethods
    for (m in allMethods) {
      sb.append("\n.method ")
      val mFlags = DalvikOpcodes.accessFlagsToSmali(m.accessFlags)
      if (mFlags.isNotEmpty()) sb.append(mFlags).append(' ')
      sb.append(m.ref.name).append('(')
        .append(m.ref.proto.paramTypes.joinToString(""))
        .append(')').append(m.ref.proto.returnType).append('\n')

      val code = m.code
      if (code != null) {
        val localsCount = (code.registersSize - code.insSize).coerceAtLeast(0)
        sb.append("    .locals ").append(localsCount).append('\n')

        fun regName(reg: Int): String =
          if (reg >= localsCount) "p${reg - localsCount}" else "v$reg"

        val labelOffsets = HashSet<Int>()
        for (insn in code.instructions) {
          if (insn.targetOffset >= 0) labelOffsets.add(insn.targetOffset)
        }
        for (t in code.tries) {
          labelOffsets.add(t.startAddr)
          labelOffsets.add(t.startAddr + t.insnCount)
          for ((_, hAddr) in t.handlers) labelOffsets.add(hAddr)
        }

        val tryStarts = code.tries.groupBy { it.startAddr }
        val tryEnds = code.tries.groupBy { it.startAddr + it.insnCount }
        val catchTargets = HashMap<Int, MutableList<String>>()
        code.tries.forEachIndexed { idx, t ->
          for ((exType, hAddr) in t.handlers) {
            val tag = if (exType == "all") ".catchall" else ".catch $exType"
            catchTargets
              .getOrPut(hAddr) { ArrayList() }
              .add("$tag {:try_start_$idx .. :try_end_$idx} :catch_$idx")
          }
        }

        for (insn in code.instructions) {
          tryEnds[insn.offset]?.forEach { t ->
            val tIdx = code.tries.indexOf(t)
            sb.append("    :try_end_").append(tIdx).append('\n')
          }
          if (labelOffsets.contains(insn.offset)) {
            sb.append("    :L").append(insn.offset.toString(16)).append('\n')
          }
          catchTargets[insn.offset]?.let { list ->
            val idx = code.tries.indexOfFirst { t -> t.handlers.any { it.second == insn.offset } }
            sb.append("    :catch_").append(idx.coerceAtLeast(0)).append('\n')
            for (line in list) sb.append("    ").append(line).append('\n')
          }
          tryStarts[insn.offset]?.forEach { t ->
            val tIdx = code.tries.indexOf(t)
            sb.append("    :try_start_").append(tIdx).append('\n')
          }

          if (insn.isSwitchPayload) {
            sb.append("    # ").append(insn.payloadComment.orEmpty()).append('\n')
            continue
          }

          sb.append("    ").append(insn.spec.name)
          val regsStr =
            if (insn.spec.format in listOf(InsnFormat.FMT_35C, InsnFormat.FMT_45CC, InsnFormat.FMT_3RC, InsnFormat.FMT_4RCC)) {
              "{${insn.regs.joinToString(", ") { regName(it) }}}"
            } else if (insn.regs.isNotEmpty()) {
              insn.regs.joinToString(", ") { regName(it) }
            } else ""

          if (regsStr.isNotEmpty()) sb.append(' ').append(regsStr)

          when (insn.spec.refKind) {
            RefKind.STRING -> {
              val s = dex.strings.getOrElse(insn.refIndex) { "" }
              sb.append(", \"").append(DexFileParser.escapeJavaString(s)).append('"')
            }
            RefKind.TYPE -> {
              val t = dex.types.getOrElse(insn.refIndex) { "Ljava/lang/Object;" }
              sb.append(", ").append(t)
            }
            RefKind.FIELD -> {
              val f = dex.fields.getOrNull(insn.refIndex)
              if (f != null) sb.append(", ").append(f.classType).append("->").append(f.name).append(':').append(f.type)
            }
            RefKind.METHOD -> {
              val mr = dex.methods.getOrNull(insn.refIndex)
              if (mr != null) {
                sb.append(", ").append(mr.classType).append("->").append(mr.name)
                  .append('(').append(mr.proto.paramTypes.joinToString("")).append(')')
                  .append(mr.proto.returnType)
              }
            }
            RefKind.NONE -> {
              if (insn.targetOffset >= 0) {
                if (regsStr.isNotEmpty()) sb.append(",")
                sb.append(" :L").append(insn.targetOffset.toString(16))
              } else if (insn.spec.format in listOf(
                  InsnFormat.FMT_11N, InsnFormat.FMT_21S, InsnFormat.FMT_21H,
                  InsnFormat.FMT_31I, InsnFormat.FMT_51L, InsnFormat.FMT_22B, InsnFormat.FMT_22S
                )) {
                sb.append(", 0x").append(java.lang.Long.toHexString(insn.literal))
              }
            }
            else -> {}
          }
          sb.append('\n')
        }
      }
      sb.append(".end method\n")
    }
    return sb.toString()
  }

  fun emitJava(
    classDef: DexClassDef,
    dex: DexFileParser,
    resourceMap: Map<Int, ResourceEntry> = emptyMap(),
  ): String {
    val pkg = DalvikOpcodes.packageOfDescriptor(classDef.descriptor)
    val fullJavaName = DalvikOpcodes.descriptorToJavaType(classDef.descriptor)
    val simpleClassName = DalvikOpcodes.simpleName(fullJavaName)

    val imports = LinkedHashSet<String>()
    fun useType(desc: String): String {
      val javaType = DalvikOpcodes.descriptorToJavaType(desc)
      val base = javaType.removeSuffix("[]")
      if (base.contains('.') && !base.startsWith("java.lang.") && !base.startsWith("$pkg.")) {
        imports.add(base)
      }
      return DalvikOpcodes.simpleName(javaType)
    }

    val body = StringBuilder(2048)
    val isInterface = (classDef.accessFlags and 0x0200) != 0
    val isEnum = (classDef.accessFlags and 0x4000) != 0
    val flags = DalvikOpcodes.accessFlagsToJava(classDef.accessFlags, isClass = true)

    if (!classDef.sourceFile.isNullOrEmpty()) {
      body.append("/* Source: ").append(classDef.sourceFile).append(" */\n")
    }
    if (flags.isNotEmpty()) body.append(flags).append(' ')
    body.append(
      when {
        isInterface -> "interface "
        isEnum -> "enum "
        else -> "class "
      }
    ).append(simpleClassName)

    if (!classDef.superclass.isNullOrEmpty() &&
      classDef.superclass != "Ljava/lang/Object;" &&
      !isInterface &&
      !isEnum
    ) {
      body.append(" extends ").append(useType(classDef.superclass))
    }
    if (classDef.interfaces.isNotEmpty()) {
      val kw = if (isInterface) " extends " else " implements "
      body.append(kw).append(classDef.interfaces.joinToString(", ") { useType(it) })
    }
    body.append(" {\n")

    val allFields = classDef.staticFields + classDef.instanceFields
    for (f in allFields) {
      val fFlags = DalvikOpcodes.accessFlagsToJava(f.accessFlags)
      body.append("    ")
      if (fFlags.isNotEmpty()) body.append(fFlags).append(' ')
      body.append(useType(f.ref.type)).append(' ').append(f.ref.name)
      if (!f.initialValue.isNullOrEmpty()) {
        body.append(" = ").append(f.initialValue)
      }
      body.append(";\n")
    }
    if (allFields.isNotEmpty()) body.append('\n')

    val allMethods = classDef.directMethods + classDef.virtualMethods
    for (m in allMethods) {
      emitJavaMethod(body, m, simpleClassName, dex, resourceMap, ::useType)
      body.append('\n')
    }

    body.append("}\n")

    val header = StringBuilder()
    if (pkg.isNotEmpty()) {
      header.append("package ").append(pkg).append(";\n\n")
    }
    if (imports.isNotEmpty()) {
      for (imp in imports.sorted()) {
        header.append("import ").append(imp).append(";\n")
      }
      header.append('\n')
    }
    header.append(body)
    return header.toString()
  }

  private fun emitJavaMethod(
    sb: StringBuilder,
    method: DexMethodDef,
    simpleClassName: String,
    dex: DexFileParser,
    resourceMap: Map<Int, ResourceEntry>,
    useType: (String) -> String,
  ) {
    val isStatic = (method.accessFlags and 0x0008) != 0
    val isAbstract = (method.accessFlags and 0x0400) != 0
    val isNative = (method.accessFlags and 0x0100) != 0
    val isConstructor = method.ref.name == "<init>"
    val isClinit = method.ref.name == "<clinit>"

    if (isClinit) {
      sb.append("    static {\n")
    } else {
      val mFlags = DalvikOpcodes.accessFlagsToJava(method.accessFlags, isMethod = true)
      sb.append("    ")
      if (mFlags.isNotEmpty()) sb.append(mFlags).append(' ')
      if (isConstructor) {
        sb.append(simpleClassName)
      } else {
        sb.append(useType(method.ref.proto.returnType)).append(' ').append(method.ref.name)
      }
      val params =
        method.ref.proto.paramTypes.mapIndexed { idx, pType ->
          "${useType(pType)} arg$idx"
        }
      sb.append('(').append(params.joinToString(", ")).append(')')
      if (isAbstract || isNative || method.code == null) {
        sb.append(";\n")
        return
      }
      sb.append(" {\n")
    }

    val code = method.code!!
    val localsCount = (code.registersSize - code.insSize).coerceAtLeast(0)

    val regExpr = HashMap<Int, String>()
    // Bind parameters to p0..pN
    var pCursor = localsCount
    if (!isStatic && pCursor < code.registersSize) {
      regExpr[pCursor++] = "this"
    }
    method.ref.proto.paramTypes.forEachIndexed { idx, pType ->
      if (pCursor < code.registersSize) {
        regExpr[pCursor] = "arg$idx"
        pCursor += if (pType == "J" || pType == "D") 2 else 1
      }
    }

    fun regVar(r: Int): String = regExpr[r] ?: "v$r"

    val branchTargets = code.instructions.mapNotNull { if (it.targetOffset >= 0) it.targetOffset else null }.toSet()
    val tryStarts = code.tries.groupBy { it.startAddr }
    val tryEnds = code.tries.groupBy { it.startAddr + it.insnCount }

    var lastInvokeResult = ""
    val newInstances = HashMap<Int, String>()
    var indent = 2

    fun line(text: String) {
      repeat(indent) { sb.append("    ") }
      sb.append(text).append('\n')
    }

    val insns = code.instructions
    var i = 0
    while (i < insns.size) {
      val insn = insns[i]
      tryEnds[insn.offset]?.forEach { t ->
        indent = (indent - 1).coerceAtLeast(2)
        val handlers = t.handlers.joinToString(" | ") { (ex, _) ->
          if (ex == "all") "Throwable" else useType(ex)
        }
        line("} catch ($handlers e) {")
      }
      tryStarts[insn.offset]?.forEach {
        line("try {")
        indent++
      }
      if (branchTargets.contains(insn.offset)) {
        line("// label_0x${insn.offset.toString(16)}:")
      }
      if (insn.isSwitchPayload) {
        i++
        continue
      }

      val op = insn.opcode
      val name = insn.spec.name
      when {
        op == 0x00 -> {} // nop
        op in 0x01..0x09 -> { // move*
          val dst = insn.regs[0]
          val src = insn.regs[1]
          regExpr[dst] = regVar(src)
        }
        op in 0x0a..0x0c -> { // move-result*
          val dst = insn.regs[0]
          val varName = "v$dst"
          regExpr[dst] = varName
          if (lastInvokeResult.isNotEmpty()) {
            line("var $varName = $lastInvokeResult;")
            lastInvokeResult = ""
          }
        }
        op == 0x0d -> { // move-exception
          val dst = insn.regs[0]
          regExpr[dst] = "e"
        }
        op == 0x0e -> line("return;")
        op in 0x0f..0x11 -> line("return ${regVar(insn.regs[0])};")
        op in 0x12..0x19 -> { // const*
          val dst = insn.regs[0]
          val lit = insn.literal
          val resComment =
            if (op in 0x12..0x15) {
              resourceMap[lit.toInt()]?.let { " /* @${it.type}/${it.name} */" }.orEmpty()
            } else ""
          val litStr =
            if (op >= 0x16) "${lit}L"
            else if (lit == 0L) "0"
            else if (lit in -99999..99999) lit.toString()
            else "0x${java.lang.Long.toHexString(lit)}$resComment"
          regExpr[dst] = if (resComment.isEmpty()) litStr else litStr
          if (resComment.isNotEmpty()) {
            line("int v$dst = $litStr;")
            regExpr[dst] = "v$dst"
          }
        }
        op == 0x1a || op == 0x1b -> { // const-string
          val dst = insn.regs[0]
          val str = dex.strings.getOrElse(insn.refIndex) { "" }
          regExpr[dst] = "\"${DexFileParser.escapeJavaString(str)}\""
        }
        op == 0x1c -> { // const-class
          val dst = insn.regs[0]
          val t = dex.types.getOrElse(insn.refIndex) { "Ljava/lang/Object;" }
          regExpr[dst] = "${useType(t)}.class"
        }
        op == 0x1f -> { // check-cast
          val dst = insn.regs[0]
          val t = dex.types.getOrElse(insn.refIndex) { "Ljava/lang/Object;" }
          regExpr[dst] = "((${useType(t)}) ${regVar(dst)})"
        }
        op == 0x20 -> { // instance-of
          val dst = insn.regs[0]
          val src = insn.regs[1]
          val t = dex.types.getOrElse(insn.refIndex) { "Ljava/lang/Object;" }
          regExpr[dst] = "(${regVar(src)} instanceof ${useType(t)})"
        }
        op == 0x21 -> { // array-length
          val dst = insn.regs[0]
          val arr = insn.regs[1]
          regExpr[dst] = "${regVar(arr)}.length"
        }
        op == 0x22 -> { // new-instance
          val dst = insn.regs[0]
          val t = dex.types.getOrElse(insn.refIndex) { "Ljava/lang/Object;" }
          newInstances[dst] = useType(t)
          regExpr[dst] = "v$dst"
        }
        op == 0x23 -> { // new-array
          val dst = insn.regs[0]
          val sizeReg = insn.regs[1]
          val t = dex.types.getOrElse(insn.refIndex) { "[Ljava/lang/Object;" }
          val jType = useType(t).removeSuffix("[]")
          regExpr[dst] = "new $jType[${regVar(sizeReg)}]"
        }
        op == 0x27 -> line("throw ${regVar(insn.regs[0])};")
        op in 0x28..0x2a -> line("goto label_0x${insn.targetOffset.toString(16)};")
        op in 0x32..0x37 -> { // if-cond two regs
          val cmp =
            when (op) {
              0x32 -> "=="
              0x33 -> "!="
              0x34 -> "<"
              0x35 -> ">="
              0x36 -> ">"
              else -> "<="
            }
          line("if (${regVar(insn.regs[0])} $cmp ${regVar(insn.regs[1])}) goto label_0x${insn.targetOffset.toString(16)};")
        }
        op in 0x38..0x3d -> { // if-cond zero
          val cmp =
            when (op) {
              0x38 -> "== 0"
              0x39 -> "!= 0"
              0x3a -> "< 0"
              0x3b -> ">= 0"
              0x3c -> "> 0"
              else -> "<= 0"
            }
          line("if (${regVar(insn.regs[0])} $cmp) goto label_0x${insn.targetOffset.toString(16)};")
        }
        op in 0x44..0x4a -> { // aget*
          regExpr[insn.regs[0]] = "${regVar(insn.regs[1])}[${regVar(insn.regs[2])}]"
        }
        op in 0x4b..0x51 -> { // aput*
          line("${regVar(insn.regs[1])}[${regVar(insn.regs[2])}] = ${regVar(insn.regs[0])};")
        }
        op in 0x52..0x58 -> { // iget*
          val f = dex.fields.getOrNull(insn.refIndex)
          val fName = f?.name ?: "field"
          regExpr[insn.regs[0]] = "${regVar(insn.regs[1])}.$fName"
        }
        op in 0x59..0x5f -> { // iput*
          val f = dex.fields.getOrNull(insn.refIndex)
          val fName = f?.name ?: "field"
          line("${regVar(insn.regs[1])}.$fName = ${regVar(insn.regs[0])};")
        }
        op in 0x60..0x66 -> { // sget*
          val f = dex.fields.getOrNull(insn.refIndex)
          if (f != null) {
            regExpr[insn.regs[0]] = "${useType(f.classType)}.${f.name}"
          }
        }
        op in 0x67..0x6d -> { // sput*
          val f = dex.fields.getOrNull(insn.refIndex)
          if (f != null) {
            line("${useType(f.classType)}.${f.name} = ${regVar(insn.regs[0])};")
          }
        }
        op in 0x6e..0x78 -> { // invoke-*
          val mr = dex.methods.getOrNull(insn.refIndex)
          if (mr != null) {
            val isInvokeStatic = op == 0x71 || op == 0x77
            val argsList =
              if (isInvokeStatic) insn.regs.map { regVar(it) }
              else insn.regs.drop(1).map { regVar(it) }

            val callExpr =
              if (!isInvokeStatic && insn.regs.isNotEmpty()) {
                val recvReg = insn.regs[0]
                if (mr.name == "<init>" && newInstances.containsKey(recvReg)) {
                  val createdType = newInstances.remove(recvReg)!!
                  val expr = "new $createdType(${argsList.joinToString(", ")})"
                  regExpr[recvReg] = "v$recvReg"
                  line("var v$recvReg = $expr;")
                  ""
                } else if (mr.name == "<init>" && regVar(recvReg) == "this") {
                  if (mr.proto.paramTypes.isNotEmpty() || mr.classType != "Ljava/lang/Object;") {
                    "super(${argsList.joinToString(", ")})"
                  } else ""
                } else {
                  val target = if (op == 0x6f || op == 0x75) "super" else regVar(recvReg)
                  "$target.${mr.name}(${argsList.joinToString(", ")})"
                }
              } else {
                "${useType(mr.classType)}.${mr.name}(${argsList.joinToString(", ")})"
              }

            if (callExpr.isNotEmpty()) {
              val nextIsMoveResult = insns.getOrNull(i + 1)?.opcode in 0x0a..0x0c
              if (nextIsMoveResult && mr.proto.returnType != "V") {
                lastInvokeResult = callExpr
              } else {
                line("$callExpr;")
              }
            }
          }
        }
        op in 0x90..0xcf -> { // binary ops
          val opSymbol =
            when {
              name.startsWith("add") -> "+"
              name.startsWith("sub") -> "-"
              name.startsWith("mul") -> "*"
              name.startsWith("div") -> "/"
              name.startsWith("rem") -> "%"
              name.startsWith("and") -> "&"
              name.startsWith("or") -> "|"
              name.startsWith("xor") -> "^"
              name.startsWith("shl") -> "<<"
              name.startsWith("ushr") -> ">>>"
              name.startsWith("shr") -> ">>"
              else -> "+"
            }
          val isTwoAddr = name.endsWith("/2addr")
          val dst = insn.regs[0]
          val lhs = if (isTwoAddr) regVar(insn.regs[0]) else regVar(insn.regs[1])
          val rhs = if (isTwoAddr) regVar(insn.regs[1]) else regVar(insn.regs[2])
          regExpr[dst] = "($lhs $opSymbol $rhs)"
        }
        op in 0xd0..0xe2 -> { // literal binops
          val dst = insn.regs[0]
          val src = regVar(insn.regs[1])
          val lit = insn.literal
          val opSymbol =
            when {
              name.startsWith("add") -> "+"
              name.startsWith("rsub") -> "-"
              name.startsWith("mul") -> "*"
              name.startsWith("div") -> "/"
              name.startsWith("rem") -> "%"
              name.startsWith("and") -> "&"
              name.startsWith("or") -> "|"
              name.startsWith("xor") -> "^"
              name.startsWith("shl") -> "<<"
              name.startsWith("ushr") -> ">>>"
              else -> ">>"
            }
          regExpr[dst] = if (name.startsWith("rsub")) "($lit - $src)" else "($src $opSymbol $lit)"
        }
      }
      i++
    }
    sb.append("    }\n")
  }
}
