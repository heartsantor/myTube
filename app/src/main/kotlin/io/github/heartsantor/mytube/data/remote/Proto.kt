package io.github.heartsantor.mytube.data.remote

import okio.Buffer

/**
 * Writes the small protobuf messages that YouTube expects in its parameters and page tokens.
 * The three field types below are all they use.
 */
internal class Proto {
    private val out = Buffer()

    fun number(field: Int, value: Long) {
        varint(field.toLong() shl 3)
        varint(value)
    }

    fun text(field: Int, value: String) = bytes(field, value.encodeToByteArray())

    fun message(field: Int, build: Proto.() -> Unit) = bytes(field, Proto().apply(build).out.readByteArray())

    private fun bytes(field: Int, value: ByteArray) {
        varint((field.toLong() shl 3) or LENGTH_DELIMITED)
        varint(value.size.toLong())
        out.write(value)
    }

    private fun varint(value: Long) {
        var rest = value
        while (rest >= 0x80) {
            out.writeByte((rest and 0x7f or 0x80).toInt())
            rest = rest ushr 7
        }
        out.writeByte(rest.toInt())
    }

    companion object {
        private const val LENGTH_DELIMITED = 2L

        /** The finished message in the web-safe alphabet, empty when nothing was written. */
        fun encode(build: Proto.() -> Unit): String = Proto().apply(build).out.readByteString().base64Url()
    }
}
