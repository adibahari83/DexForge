package com.example.decompiler

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets

internal interface ByteSource : Closeable {
  val size: Int
  fun getByte(index: Int): Byte
  fun getBytes(index: Int, dst: ByteArray)
  override fun close() {}
}

internal class ByteArraySource(private val data: ByteArray) : ByteSource {
  override val size: Int get() = data.size
  override fun getByte(index: Int): Byte = data[index]
  override fun getBytes(index: Int, dst: ByteArray) {
    System.arraycopy(data, index, dst, 0, dst.size)
  }
}

internal class MappedFileSource(file: File) : ByteSource {
  private val raf = RandomAccessFile(file, "r")
  private val channel = raf.channel
  private val buffer: MappedByteBuffer =
    channel.map(FileChannel.MapMode.READ_ONLY, 0L, file.length().coerceAtMost(Int.MAX_VALUE.toLong()))

  override val size: Int = file.length().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

  override fun getByte(index: Int): Byte = buffer.get(index)

  override fun getBytes(index: Int, dst: ByteArray) {
    val dup = buffer.duplicate()
    dup.position(index)
    dup.get(dst)
  }

  override fun close() {
    runCatching { channel.close() }
    runCatching { raf.close() }
  }
}

internal class BinaryReader(private val source: ByteSource, initialPos: Int = 0) {
  constructor(data: ByteArray, initialPos: Int = 0) : this(ByteArraySource(data), initialPos)

  var pos: Int = initialPos

  val size: Int
    get() = source.size

  val remaining: Int
    get() = (source.size - pos).coerceAtLeast(0)

  fun hasRemaining(bytes: Int): Boolean = pos >= 0 && pos + bytes <= source.size

  fun seek(newPos: Int) {
    pos = newPos.coerceIn(0, source.size)
  }

  fun skip(bytes: Int) {
    seek(pos + bytes)
  }

  fun readUByte(): Int {
    if (!hasRemaining(1)) return 0
    return source.getByte(pos++).toInt() and 0xFF
  }

  fun readByte(): Byte {
    if (!hasRemaining(1)) return 0
    return source.getByte(pos++)
  }

  fun readUShort(): Int {
    if (!hasRemaining(2)) {
      pos = source.size
      return 0
    }
    val b0 = source.getByte(pos++).toInt() and 0xFF
    val b1 = source.getByte(pos++).toInt() and 0xFF
    return b0 or (b1 shl 8)
  }

  fun readShort(): Short = readUShort().toShort()

  fun readInt(): Int {
    if (!hasRemaining(4)) {
      pos = source.size
      return 0
    }
    val b0 = source.getByte(pos++).toInt() and 0xFF
    val b1 = source.getByte(pos++).toInt() and 0xFF
    val b2 = source.getByte(pos++).toInt() and 0xFF
    val b3 = source.getByte(pos++).toInt() and 0xFF
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  fun readUInt(): Long = readInt().toLong() and 0xFFFFFFFFL

  fun readBytes(length: Int): ByteArray {
    if (length <= 0) return ByteArray(0)
    val safeLen = length.coerceAtMost(remaining)
    if (safeLen <= 0) return ByteArray(0)
    val out = ByteArray(safeLen)
    source.getBytes(pos, out)
    pos += safeLen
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
    val limit = source.size
    while (pos < limit && source.getByte(pos).toInt() != 0) {
      pos++
    }
    val len = (pos - start).coerceAtLeast(0)
    val raw = ByteArray(len)
    if (len > 0) source.getBytes(start, raw)
    if (pos < limit && source.getByte(pos).toInt() == 0) {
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
    if (offset < 0 || offset + 4 > source.size) return 0
    val b0 = source.getByte(offset).toInt() and 0xFF
    val b1 = source.getByte(offset + 1).toInt() and 0xFF
    val b2 = source.getByte(offset + 2).toInt() and 0xFF
    val b3 = source.getByte(offset + 3).toInt() and 0xFF
    return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
  }

  fun readUShortAt(offset: Int): Int {
    if (offset < 0 || offset + 2 > source.size) return 0
    val b0 = source.getByte(offset).toInt() and 0xFF
    val b1 = source.getByte(offset + 1).toInt() and 0xFF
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
