package com.example

import com.example.decompiler.AxmlDecoder
import com.example.decompiler.BinaryReader
import com.example.decompiler.DalvikOpcodes
import com.example.decompiler.DexCodeEmitter
import com.example.decompiler.DexFileParser
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecompilerEngineTest {

  @Test
  fun descriptorConversionHandlesPrimitivesArraysAndClasses() {
    assertEquals("void", DalvikOpcodes.descriptorToJavaType("V"))
    assertEquals("int", DalvikOpcodes.descriptorToJavaType("I"))
    assertEquals("java.lang.String", DalvikOpcodes.descriptorToJavaType("Ljava/lang/String;"))
    assertEquals("int[][]", DalvikOpcodes.descriptorToJavaType("[[I"))
    assertEquals("com.example.Outer.Inner", DalvikOpcodes.descriptorToJavaType("Lcom/example/Outer\$Inner;"))
  }

  @Test
  fun manifestSummaryExtractsPackagePermissionsAndComponents() {
    val xml =
      """
      <?xml version="1.0" encoding="utf-8"?>
      <manifest xmlns:android="http://schemas.android.com/apk/res/android"
          package="com.demo.sample"
          android:versionCode="42"
          android:versionName="2.1.0">
          <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="35" />
          <uses-permission android:name="android.permission.INTERNET" />
          <application android:label="SampleApp">
              <activity android:name="com.demo.sample.MainActivity" />
              <service android:name="com.demo.sample.SyncService" />
          </application>
      </manifest>
      """.trimIndent()

    val summary = AxmlDecoder.parseManifestSummary(xml)
    assertEquals("com.demo.sample", summary.packageName)
    assertEquals("SampleApp", summary.applicationLabel)
    assertEquals("2.1.0", summary.versionName)
    assertEquals("42", summary.versionCode)
    assertEquals("24", summary.minSdk)
    assertEquals("35", summary.targetSdk)
    assertEquals(listOf("android.permission.INTERNET"), summary.permissions)
    assertEquals(listOf("com.demo.sample.MainActivity"), summary.activities)
    assertEquals(listOf("com.demo.sample.SyncService"), summary.services)
  }

  @Test
  fun binaryReaderParsesUleb128AndMutf8() {
    val bytes = byteArrayOf(0x05, 'H'.code.toByte(), 'e'.code.toByte(), 'l'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(), 0x00)
    val reader = BinaryReader(bytes)
    assertEquals("Hello", reader.readMutf8String())

    val lebBytes = byteArrayOf(0x80.toByte(), 0x01) // 128
    assertEquals(128, BinaryReader(lebBytes).readUleb128())
  }

  @Test
  fun dexParserAndEmitterDecompileValidMinimalDex() {
    val dexBytes = buildMinimalDex()
    val parser = DexFileParser(dexBytes)
    val classes = parser.readAllClasses()
    assertTrue("DEX should be valid", parser.isValid)
    assertEquals(1, classes.size)

    val cls = classes.first()
    val smali = DexCodeEmitter.emitSmali(cls, parser)
    val java = DexCodeEmitter.emitJava(cls, parser)

    assertTrue(smali.contains(".class public Lcom/test/Hello;"))
    assertTrue(smali.contains(".method public static greet()Ljava/lang/String;"))
    assertTrue(smali.contains("const-string v0, \"Hi Dex\""))

    assertTrue(java.contains("package com.test;"))
    assertTrue(java.contains("public class Hello"))
    assertTrue(java.contains("return \"Hi Dex\";"))
  }

  private fun buildMinimalDex(): ByteArray {
    // Strings:
    // 0: "()Ljava/lang/String;" (shorty "L")
    // 1: "Hi Dex"
    // 2: "L"
    // 3: "Lcom/test/Hello;"
    // 4: "Ljava/lang/Object;"
    // 5: "Ljava/lang/String;"
    // 6: "greet"
    val strings = listOf("()Ljava/lang/String;", "Hi Dex", "L", "Lcom/test/Hello;", "Ljava/lang/Object;", "Ljava/lang/String;", "greet")

    // Types:
    // 0: 3 (Lcom/test/Hello;)
    // 1: 4 (Ljava/lang/Object;)
    // 2: 5 (Ljava/lang/String;)
    val typeStrIndices = intArrayOf(3, 4, 5)

    // Layout:
    // 0..111: header (112)
    // 112..139: string_ids (7 * 4 = 28)
    // 140..151: type_ids (3 * 4 = 12)
    // 152..163: proto_ids (1 * 12 = 12) -> shorty=2, retType=2, paramsOff=0
    // 164..171: method_ids (1 * 8 = 8) -> classIdx=0, protoIdx=0, nameIdx=6
    // 172..203: class_defs (1 * 32 = 32)
    val stringIdsOff = 112
    val typeIdsOff = stringIdsOff + strings.size * 4
    val protoIdsOff = typeIdsOff + typeStrIndices.size * 4
    val methodIdsOff = protoIdsOff + 12
    val classDefsOff = methodIdsOff + 8
    val dataStart = classDefsOff + 32

    val dataBuf = ByteArrayOutputStream()
    val stringDataOffsets = IntArray(strings.size)
    strings.forEachIndexed { idx, s ->
      stringDataOffsets[idx] = dataStart + dataBuf.size()
      val utf8 = s.toByteArray(StandardCharsets.UTF_8)
      dataBuf.write(utf8.size) // uleb128 length (<128)
      dataBuf.write(utf8)
      dataBuf.write(0)
    }

    // Align 4 bytes for code_item
    while ((dataStart + dataBuf.size()) % 4 != 0) dataBuf.write(0)
    val codeOff = dataStart + dataBuf.size()
    // code_item: registers=1, ins=0, outs=0, tries=0, debug=0, insns_size=3
    // insns: const-string v0, string#1 (0x001a, 0x0001); return-object v0 (0x0011)
    fun writeU16(v: Int) {
      dataBuf.write(v and 0xFF)
      dataBuf.write((v shr 8) and 0xFF)
    }
    fun writeU32(v: Int) {
      dataBuf.write(v and 0xFF)
      dataBuf.write((v shr 8) and 0xFF)
      dataBuf.write((v shr 16) and 0xFF)
      dataBuf.write((v shr 24) and 0xFF)
    }
    writeU16(1) // registers_size
    writeU16(0) // ins_size
    writeU16(0) // outs_size
    writeU16(0) // tries_size
    writeU32(0) // debug_info_off
    writeU32(3) // insns_size
    writeU16(0x001a) // const-string v0
    writeU16(1) // string index 1 ("Hi Dex")
    writeU16(0x0011) // return-object v0

    // class_data_item
    val classDataOff = dataStart + dataBuf.size()
    dataBuf.write(0) // static_fields_size
    dataBuf.write(0) // instance_fields_size
    dataBuf.write(1) // direct_methods_size
    dataBuf.write(0) // virtual_methods_size
    // direct method 0: method_idx_diff=0, access_flags=0x0009 (public static), code_off=codeOff
    fun writeUleb128(value: Int) {
      var v = value
      do {
        var b = v and 0x7F
        v = v ushr 7
        if (v != 0) b = b or 0x80
        dataBuf.write(b)
      } while (v != 0)
    }
    writeUleb128(0)
    writeUleb128(0x0009)
    writeUleb128(codeOff)

    val dataBytes = dataBuf.toByteArray()
    val totalSize = dataStart + dataBytes.size
    val out = ByteArray(totalSize)

    fun putU16(pos: Int, v: Int) {
      out[pos] = (v and 0xFF).toByte()
      out[pos + 1] = ((v shr 8) and 0xFF).toByte()
    }
    fun putU32(pos: Int, v: Int) {
      out[pos] = (v and 0xFF).toByte()
      out[pos + 1] = ((v shr 8) and 0xFF).toByte()
      out[pos + 2] = ((v shr 16) and 0xFF).toByte()
      out[pos + 3] = ((v shr 24) and 0xFF).toByte()
    }

    "dex\n035\u0000".toByteArray(StandardCharsets.US_ASCII).copyInto(out, 0)
    putU32(32, totalSize) // file_size
    putU32(36, 112) // header_size
    putU32(40, 0x12345678) // endian_tag
    putU32(56, strings.size)
    putU32(60, stringIdsOff)
    putU32(64, typeStrIndices.size)
    putU32(68, typeIdsOff)
    putU32(72, 1)
    putU32(76, protoIdsOff)
    putU32(80, 0)
    putU32(84, 0)
    putU32(88, 1)
    putU32(92, methodIdsOff)
    putU32(96, 1)
    putU32(100, classDefsOff)
    putU32(104, dataBytes.size)
    putU32(108, dataStart)

    stringDataOffsets.forEachIndexed { i, off -> putU32(stringIdsOff + i * 4, off) }
    typeStrIndices.forEachIndexed { i, sIdx -> putU32(typeIdsOff + i * 4, sIdx) }

    // proto 0
    putU32(protoIdsOff, 2) // shorty_idx ("L")
    putU32(protoIdsOff + 4, 2) // return_type_idx (String)
    putU32(protoIdsOff + 8, 0) // parameters_off

    // method 0
    putU16(methodIdsOff, 0) // class_idx
    putU16(methodIdsOff + 2, 0) // proto_idx
    putU32(methodIdsOff + 4, 6) // name_idx ("greet")

    // class_def 0
    putU32(classDefsOff, 0) // class_idx
    putU32(classDefsOff + 4, 0x0001) // public
    putU32(classDefsOff + 8, 1) // superclass_idx (Object)
    putU32(classDefsOff + 12, 0) // interfaces_off
    putU32(classDefsOff + 16, -1) // source_file_idx
    putU32(classDefsOff + 20, 0) // annotations_off
    putU32(classDefsOff + 24, classDataOff)
    putU32(classDefsOff + 28, 0) // static_values_off

    dataBytes.copyInto(out, dataStart)
    return out
  }
}
