package io.github.heartsantor.mytube.data.backup

import java.io.Reader

/** Reads tables as spreadsheets write them: cells in quotes may contain commas, line breaks and doubled quotes. */
internal fun csvRows(reader: Reader): Sequence<List<String>> = sequence {
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var quoted = false
    var next = reader.read()
    while (next >= 0) {
        val char = next.toChar()
        next = reader.read()
        when {
            char == '"' && quoted && next == '"'.code -> {
                cell.append('"')
                next = reader.read()
            }
            char == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
            quoted -> cell.append(char)
            char == ',' -> {
                row += cell.toString()
                cell.clear()
            }
            char == '\n' -> {
                row += cell.toString()
                cell.clear()
                yield(row)
                row = ArrayList()
            }
            char != '\r' -> cell.append(char)
        }
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) yield(row + cell.toString())
}

internal fun csvRow(vararg cells: String) =
    cells.joinToString(",", postfix = "\r\n") { if (it.any(",\"\r\n"::contains)) "\"${it.replace("\"", "\"\"")}\"" else it }
