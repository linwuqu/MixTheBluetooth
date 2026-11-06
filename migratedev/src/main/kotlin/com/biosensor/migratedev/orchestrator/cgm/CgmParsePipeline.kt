package com.biosensor.migratedev.orchestrator.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.CgmRecordParser
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CharsetDecoder
import java.nio.charset.CodingErrorAction

fun interface CgmParsePipeline {
    suspend fun parse(bytes: ByteArray): List<CgmRecord>
}

class SequentialCgmParsePipeline : CgmParsePipeline {
    private val decoder = SessionTextDecoder()
    private val assembler = LineAssembler()
    private val parser = RecordParser()

    override suspend fun parse(bytes: ByteArray): List<CgmRecord> {
        val text = when (val out = decoder.accept(bytes)) {
            is SessionTextDecoder.Output.Text -> out.text
            is SessionTextDecoder.Output.Failed -> return emptyList()
        }
        return assembler.accept(text).mapNotNull(parser::parse)
    }
}

class SessionTextDecoder(
    private val charsetName: String = "GBK"
) {
    private val decoder: CharsetDecoder = Charset.forName(charsetName).newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)

    private var pendingBytes: ByteArray = byteArrayOf()

    sealed interface Output {
        data class Text(val text: String) : Output
        data class Failed(val message: String) : Output
    }

    fun accept(bytes: ByteArray): Output {
        val input = ByteBuffer.wrap(pendingBytes + bytes)
        val output = CharBuffer.allocate((pendingBytes.size + bytes.size) * 2)
        return try {
            while (true) {
                val result = decoder.decode(input, output, false)
                when {
                    result.isUnderflow -> break
                    result.isOverflow -> break
                    else -> {
                        input.position(input.position() + maxOf(1, result.length()))
                    }
                }
            }
            val tail = input.slice()
            val tailBytes = ByteArray(tail.remaining())
            tail.get(tailBytes)
            pendingBytes = tailBytes
            output.flip()
            Output.Text(output.toString().filter { it.code != 0 })
        } catch (e: CharacterCodingException) {
            Output.Failed("解码失败($charsetName): ${e.javaClass.simpleName}")
        }
    }
}

class LineAssembler {
    private var pendingText: String = ""

    fun accept(text: String): List<String> {
        val joined = pendingText + text
        if (joined.isEmpty()) return emptyList()
        val parts = joined.split('\n')
        if (parts.size == 1) {
            pendingText = joined
            return emptyList()
        }
        val complete = parts.dropLast(1)
            .map { it.trimEnd('\r') }
            .filter { it.isNotEmpty() }
        pendingText = parts.last()
        return complete
    }
}

class RecordParser {
    fun parse(line: String): CgmRecord? = CgmRecordParser.parse(line)
}
