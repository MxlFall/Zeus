package com.zeus.filemanager

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Leitor de arquivos RPG Maker.
 * Suporta:
 * - RPG Maker MV/MZ: .rpgproject, .json (JSON nativo)
 * - RPG Maker XP/VX/VX Ace: .rxdata, .rvdata, .rvdata2 (Ruby Marshal)
 */
object RpgMakerReader {

    sealed class RpgData {
        data class Json(val pretty: String, val raw: JSONObject?) : RpgData()
        data class JsonArray(val pretty: String, val raw: JSONArray?) : RpgData()
        data class Marshal(val pretty: String, val value: RubyMarshalParser.RubyValue?) : RpgData()
        data class Unknown(val reason: String) : RpgData()
    }

    enum class RpgType {
        MV_MZ_PROJECT,  // .rpgproject
        MV_MZ_JSON,     // .json
        XP_VX_ACE,      // .rxdata, .rvdata, .rvdata2
        UNKNOWN
    }

    fun detectType(file: File): RpgType {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".rpgproject") -> RpgType.MV_MZ_PROJECT
            name.endsWith(".json") -> RpgType.MV_MZ_JSON
            name.endsWith(".rxdata") || name.endsWith(".rvdata") || name.endsWith(".rvdata2") -> RpgType.XP_VX_ACE
            else -> RpgType.UNKNOWN
        }
    }

    fun isRpgMakerFile(file: File): Boolean {
        return detectType(file) != RpgType.UNKNOWN
    }

    fun read(file: File): RpgData {
        return when (detectType(file)) {
            RpgType.MV_MZ_PROJECT, RpgType.MV_MZ_JSON -> readJson(file)
            RpgType.XP_VX_ACE -> readMarshal(file)
            RpgType.UNKNOWN -> RpgData.Unknown("Formato nao reconhecido")
        }
    }

    private fun readJson(file: File): RpgData {
        return try {
            val content = file.readText()
            val trimmed = content.trim()
            when {
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(content)
                    RpgData.Json(obj.toString(2), obj)
                }
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(content)
                    RpgData.JsonArray(arr.toString(2), arr)
                }
                else -> RpgData.Unknown("JSON invalido")
            }
        } catch (e: Exception) {
            RpgData.Unknown("Erro JSON: ${e.message}")
        }
    }

    private fun readMarshal(file: File): RpgData {
        val value = RubyMarshalParser.parse(file)
        return if (value != null) {
            RpgData.Marshal(RubyMarshalParser.toReadable(value), value)
        } else {
            RpgData.Unknown("Erro ao parsear Ruby Marshal")
        }
    }
}
