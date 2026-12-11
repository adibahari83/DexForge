package com.example.decompiler

import java.nio.charset.StandardCharsets

internal class BinaryReader(private val data: ByteArray, initialPos: Int = 0) {
  var pos: Int = initialPos

  val size: Int
    get() = data.size

  val remaining: Int
    get() = (data.size - pos).coerceAtLeast(0)

  fun hasRemaining(bytes: Int): Boolean = pos >= 0 && pos + bytes <= data.size

  fun seek(newPos: Int) {
    pos = newPos.coerceIn(0, data.size)
  }

  fun skip(bytes: Int) {
    seek(pos + bytes)
  }

  fun readUByte(): Int {
    if (!hasRemaining(1)) return 0
    return data[pos++].toInt() and 0xFF
  }

  fun readByte(): Byte {
    if (!hasRemaining(1)) return 0
    return data[pos++]
  }

  fun readUShort(): Int {
    if (!hasRemaining(2)) {
      pos = data.size
      return 0
    }
    val b0 = data[pos++].toInt() and 0xFF
    val b1 = data[pos++].toInt() and 0xFF
    return b0 or (b1 shl 8)
  }

  fun readShort(): Short = readUShort().toShort()

  fun readInt(): Int {
    if (!hasRemaining(4)) {
      pos = data.size
      return 0
    }
    val b0 = data[pos++].toInt() and 0xFF
    val b1 = data[pos++].toInt() and 0xFF
    val b2 = data[pos++].toInt() and 0xFF
    val b3 = data[pos++].toInt() and 0xFF
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  fun readUInt(): Long = readInt().toLong() and 0xFFFFFFFFL

  fun readLong(): Long {
    val low = readUInt()
    val high = readUInt()
    return low or (high shl 32)
  }

  fun readBytes(length: Int): ByteArray {
    if (length <= 0 || !hasRemaining(length)) {
      val avail = remaining
      if (avail <= 0) return ByteArray(0)
      val out = data.copyOfRange(pos, pos + avail)
      pos += avail
      return out
    }
    val out = data.copyOfRange(pos, pos + length)
    pos += length
    return out
  }

  fun readUleb128(): Int {
    var result = 0
    var shift = 0
    while (shift < 35 && hasRemaining(1)) {
      val b = readUByte()
      result = result or ((b and 0x7F) shl shift)
      if ((b and 0x80) == 0) break
      shift += 7
    }
    return result
  }

  fun readUleb128p1(): Int = readUleb128() - 1

  fun readSleb128(): Int {
    var result = 0
    var shift = 0
    var b = 0
    while (shift < 35 && hasRemaining(1)) {
      b = readUByte()
      result = result or ((b and 0x7F) shl shift)
      shift += 7
      if ((b and 0x80) == 0) break
    }
    if (shift < 32 && (b and 0x40) != 0) {
      result = result or (-1 shl shift)
    }
    return result
  }

  fun readMutf8String(): String {
    readUleb128() // utf16_size
    val start = pos
    while (pos < data.size && data[pos].toInt() != 0) {
      pos++
    }
    val raw = data.copyOfRange(start, pos)
    if (pos < data.size && data[pos].toInt() == 0) {
      pos++
    }
    return decodeMutf8(raw)
  }

  fun readFixedAscii(length: Int): String {
    val bytes = readBytes(length)
    val zeroIdx = bytes.indexOf(0)
    val slice = if (zeroIdx >= 0) bytes.copyOfRange(0, zeroIdx) else bytes
    return String(slice, StandardCharsets.US_ASCII)
  }

  fun readIntAt(offset: Int): Int {
    if (offset < 0 || offset + 4 > data.size) return 0
    val b0 = data[offset].toInt() and 0xFF
    val b1 = data[offset + 1].toInt() and 0xFF
    val b2 = data[offset + 2].toInt() and 0xFF
    val b3 = data[offset + 3].toInt() and 0xFF
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  fun readUShortAt(offset: Int): Int {
    if (offset < 0 || offset + 2 > data.size) return 0
    val b0 = data[offset].toInt() and 0xFF
    val b1 = data[offset + 1].toInt() and 0xFF
    return b0 or (b1 shl 8)
  }

  companion object {
    fun decodeMutf8(bytes: ByteArray): String {
      val sb = StringBuilder(bytes.size)
      var i = 0
      while (i < bytes.size) {
        val a = bytes[i].toInt() and 0xFF
        when {
          a < 0x80 -> {
            sb.append(a.toChar())
            i++
          }
          (a and 0xE0) == 0xC0 && i + 1 < bytes.size -> {
            val b = bytes[i + 1].toInt() and 0xFF
            sb.append((((a and 0x1F) shl 6) or (b and 0x3F)).toChar())
            i += 2
          }
          (a and 0xF0) == 0xE0 && i + 2 < bytes.size -> {
            val b = bytes[i + 1].toInt() and 0xFF
            val c = bytes[i + 2].toInt() and 0xFF
            sb.append((((a and 0x0F) shl 12) or ((b and 0x3F) shl 6) or (c and 0x3F)).toChar())
            i += 3
          }
          else -> {
            sb.append('?')
            i++
          }
        }
      }
      return sb.toString()
    }
  }
}
