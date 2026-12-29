package com.zeus.filemanager

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parser basico do formato Ruby Marshal (usado por RPGMaker XP/VX/VX Ace).
 * Suporta os tipos principais: nil, true, false, Fixnum, String, Symbol,
 * Array, Hash, Float, Object, Struct, Class, Module.
 */
object RubyMarshalParser {

    sealed class RubyValue {
        data class Nil : RubyValue()
        data class Bool(val value: Boolean) : RubyValue()
        data class Fixnum(val value: Long) : RubyValue()
        data class Bignum(val value: String) : RubyValue()
        data class FloatValue(val value: Double) : RubyValue()
        data class StringValue(val value: String, val encoding: String? = null) : RubyValue()
        data class Symbol(val value: String) : RubyValue()
        data class ArrayValue(val elements: List<RubyValue>) : RubyValue()
        data class HashValue(val pairs: List<Pair<RubyValue, RubyValue>>, val default: RubyValue? = null) : RubyValue()
        data class ObjectValue(val className: String, val ivars: Map<String, RubyValue>) : RubyValue()
        data class StructValue(val structName: String, val members: Map<String, RubyValue>) : RubyValue()
        data class ClassValue(val name: String) : RubyValue()
        data class ModuleValue(val name: String) : RubyValue()
        data class Unknown(val typeCode: Int, val raw: ByteArray) : RubyValue()
    }

    private class Parser(private val buffer: ByteBuffer) {
        private val symbols = mutableListOf<String>()
        private val objects = mutableListOf<RubyValue>()

        fun parse(): RubyValue {
            // Header: version 4.8
            val major = buffer.get()
            val minor = buffer.get()
            if (major != 0x04.toByte() || minor != 0x08.toByte()) {
                throw IllegalArgumentException("Invalid marshal version: $major.$minor")
            }
            return readValue()
        }

        private fun readValue(): RubyValue {
            val typeByte = buffer.get().toInt() and 0xFF
            return when (typeByte.toChar()) {
                '0' -> RubyValue.Nil()
                'T' -> RubyValue.Bool(true)
                'F' -> RubyValue.Bool(false)
                'i' -> RubyValue.Fixnum(readFixnum())
                'l' -> readBignum()
                'f' -> RubyValue.FloatValue(readFloat())
                '"' -> readString()
                ':' -> readSymbol()
                ';' -> readSymbolLink()
                '@' -> readObjectLink()
                '[' -> readArray()
                '{' -> readHash(null)
                '}' -> readHash(readValue())
                'I' -> readInstanceVar()
                'S' -> readStruct()
                'o' -> readObject()
                'c' -> RubyValue.ClassValue(readStringRaw())
                'm' -> RubyValue.ModuleValue(readStringRaw())
                'M' -> RubyValue.ModuleValue(readStringRaw())
                'u' -> readUserDefined()
                'U' -> readUserMarshal()
                'C' -> readUserClass()
                'e' -> readExtended()
                else -> RubyValue.Unknown(typeByte, byteArrayOf(typeByte.toByte()))
            }
        }

        private fun readFixnum(): Long {
            val first = buffer.get().toInt()
            return when {
                first == 0 -> 0
                first in 5..127 -> (first - 5).toLong()
                first in -128..-5 -> (first + 5).toLong()
                first in 1..4 -> {
                    var result = 0L
                    for (i in 0 until first) {
                        result = result or ((buffer.get().toLong() and 0xFF) shl (i * 8))
                    }
                    result
                }
                first in -4..-1 -> {
                    var result = -1L
                    for (i in 0 until -first) {
                        result = result and (0xFFL shl (i * 8)).inv()
                        result = result or ((buffer.get().toLong() and 0xFF) shl (i * 8))
                    }
                    result
                }
                else -> 0
            }
        }

        private fun readBignum(): RubyValue.Bignum {
            val sign = buffer.get().toInt().toChar()
            val len = readFixnum().toInt()
            val bytes = ByteArray(len * 2)
            buffer.get(bytes)
            // Simple hex representation
            val hex = bytes.joinToString("") { "%02x".format(it) }
            return RubyValue.Bignum(if (sign == '-') "-$hex" else hex)
        }

        private fun readFloat(): Double {
            val len = buffer.get().toInt()
            if (len == 0) return 0.0
            val bytes = ByteArray(len)
            buffer.get(bytes)
            val str = String(bytes, Charsets.US_ASCII)
            return str.toDoubleOrNull() ?: 0.0
        }

        private fun readString(): RubyValue.StringValue {
            val len = readFixnum().toInt()
            val bytes = ByteArray(len)
            buffer.get(bytes)
            val str = String(bytes, Charsets.UTF_8)
            val value = RubyValue.StringValue(str)
            objects.add(value)
            return value
        }

        private fun readStringRaw(): String {
            val len = readFixnum().toInt()
            val bytes = ByteArray(len)
            buffer.get(bytes)
            return String(bytes, Charsets.UTF_8)
        }

        private fun readSymbol(): RubyValue.Symbol {
            val name = readStringRaw()
            symbols.add(name)
            return RubyValue.Symbol(name)
        }

        private fun readSymbolLink(): RubyValue.Symbol {
            val index = readFixnum().toInt()
            val name = symbols.getOrElse(index) { "symbol#$index" }
            return RubyValue.Symbol(name)
        }

        private fun readObjectLink(): RubyValue {
            val index = readFixnum().toInt()
            return objects.getOrElse(index) { RubyValue.Nil() }
        }

        private fun readArray(): RubyValue.ArrayValue {
            val size = readFixnum().toInt()
            val elements = mutableListOf<RubyValue>()
            repeat(size) {
                elements.add(readValue())
            }
            val arr = RubyValue.ArrayValue(elements)
            objects.add(arr)
            return arr
        }

        private fun readHash(default: RubyValue?): RubyValue.HashValue {
            val size = readFixnum().toInt()
            val pairs = mutableListOf<Pair<RubyValue, RubyValue>>()
            repeat(size) {
                val key = readValue()
                val value = readValue()
                pairs.add(key to value)
            }
            val hash = RubyValue.HashValue(pairs, default)
            objects.add(hash)
            return hash
        }

        private fun readInstanceVar(): RubyValue {
            val obj = readValue()
            val count = readFixnum().toInt()
            val ivars = mutableMapOf<String, RubyValue>()
            repeat(count) {
                val name = readValue()
                val value = readValue()
                val key = when (name) {
                    is RubyValue.Symbol -> name.value
                    is RubyValue.StringValue -> name.value
                    else -> name.toString()
                }
                ivars[key] = value
            }
            return when (obj) {
                is RubyValue.StringValue -> obj.copy(encoding = ivars.keys.firstOrNull { it.contains("encoding") } ?: obj.encoding)
                else -> obj
            }
        }

        private fun readStruct(): RubyValue.StructValue {
            val structName = readStringRaw()
            val count = readFixnum().toInt()
            val members = mutableMapOf<String, RubyValue>()
            repeat(count) {
                val name = readSymbol().value
                val value = readValue()
                members[name] = value
            }
            return RubyValue.StructValue(structName, members)
        }

        private fun readObject(): RubyValue.ObjectValue {
            val className = readStringRaw()
            val count = readFixnum().toInt()
            val ivars = mutableMapOf<String, RubyValue>()
            repeat(count) {
                val name = readValue()
                val value = readValue()
                val key = when (name) {
                    is RubyValue.Symbol -> name.value
                    is RubyValue.StringValue -> name.value
                    else -> name.toString()
                }
                ivars[key] = value
            }
            return RubyValue.ObjectValue(className, ivars)
        }

        private fun readUserDefined(): RubyValue {
            val className = readStringRaw()
            val len = readFixnum().toInt()
            val data = ByteArray(len)
            buffer.get(data)
            return RubyValue.ObjectValue("$className(user)", mapOf("data" to RubyValue.StringValue(String(data, Charsets.ISO_8859_1))))
        }

        private fun readUserMarshal(): RubyValue {
            val className = readStringRaw()
            val obj = readValue()
            return RubyValue.ObjectValue(className, mapOf("value" to obj))
        }

        private fun readUserClass(): RubyValue {
            val className = readStringRaw()
            val obj = readValue()
            return RubyValue.ObjectValue(className, mapOf("value" to obj))
        }

        private fun readExtended(): RubyValue {
            val module = readValue()
            val obj = readValue()
            return obj
        }
    }

    fun parse(file: File): RubyValue? {
        return try {
            val bytes = file.readBytes()
            if (bytes.size < 2) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            Parser(buffer).parse()
        } catch (e: Exception) {
            null
        }
    }

    fun parse(bytes: ByteArray): RubyValue? {
        return try {
            if (bytes.size < 2) return null
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            Parser(buffer).parse()
        } catch (e: Exception) {
            null
        }
    }

    fun toReadable(value: RubyValue, indent: Int = 0): String {
        val pad = "  ".repeat(indent)
        return when (value) {
            is RubyValue.Nil -> "nil"
            is RubyValue.Bool -> value.value.toString()
            is RubyValue.Fixnum -> value.value.toString()
            is RubyValue.Bignum -> value.value
            is RubyValue.FloatValue -> value.value.toString()
            is RubyValue.StringValue -> "\"${value.value}\""
            is RubyValue.Symbol -> ":${value.value}"
            is RubyValue.ArrayValue -> {
                if (value.elements.isEmpty()) "[]"
                else {
                    val items = value.elements.joinToString(",\n") { toReadable(it, indent + 1) }
                    "[\n$pad  $items\n$pad]"
                }
            }
            is RubyValue.HashValue -> {
                if (value.pairs.isEmpty()) "{}"
                else {
                    val items = value.pairs.joinToString(",\n") { (k, v) ->
                        "$pad  ${toReadable(k, indent + 1)} => ${toReadable(v, indent + 1)}"
                    }
                    "{\n$items\n$pad}"
                }
            }
            is RubyValue.ObjectValue -> {
                val items = value.ivars.entries.joinToString(",\n") { (k, v) ->
                    "$pad  $k: ${toReadable(v, indent + 1)}"
                }
                "#<${value.className}\n$items\n$pad>"
            }
            is RubyValue.StructValue -> {
                val items = value.members.entries.joinToString(",\n") { (k, v) ->
                    "$pad  $k: ${toReadable(v, indent + 1)}"
                }
                "#<struct ${value.structName}\n$items\n$pad>"
            }
            is RubyValue.ClassValue -> value.name
            is RubyValue.ModuleValue -> value.name
            is RubyValue.Unknown -> "<unknown type 0x${value.typeCode.toString(16)}>"
        }
    }
}
