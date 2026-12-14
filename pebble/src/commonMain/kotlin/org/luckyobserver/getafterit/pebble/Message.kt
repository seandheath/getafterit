package org.luckyobserver.getafterit.pebble

/** An AppMessage to or from the watch: values by [Keys]. */
typealias Message = Map<UInt, Value>

/** A value in a [Message], in its wire type. */
sealed interface Value {
    data class UInt8(val value: Int) : Value
    data class UInt16(val value: Int) : Value
    data class Int32(val value: Int) : Value
    data class UInt32(val value: Long) : Value
    class Bytes(val value: ByteArray) : Value
    data class Text(val value: String) : Value
}

/** The bytes [message] takes in the watch's inbox: a count byte, then each value with its 7-byte header. */
fun messageBytes(message: Message): Int = 1 + message.values.sumOf { v ->
    7 + when (v) {
        is Value.Bytes -> v.value.size
        is Value.Int32, is Value.UInt32 -> 4
        is Value.UInt16 -> 2
        is Value.UInt8 -> 1
        is Value.Text -> v.value.encodeToByteArray().size + 1
    }
}
