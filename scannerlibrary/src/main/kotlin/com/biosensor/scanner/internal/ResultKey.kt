package com.biosensor.scanner.internal

import com.biosensor.scanner.api.ScanResult

internal data class ResultKey(
    val formatName: String,
    val text: String?,
    val bytes: List<Byte>,
) {
    companion object {
        fun from(result: ScanResult): ResultKey = ResultKey(
            formatName = result.format.name,
            text = result.text,
            bytes = result.rawBytes?.toList().orEmpty(),
        )
    }
}
