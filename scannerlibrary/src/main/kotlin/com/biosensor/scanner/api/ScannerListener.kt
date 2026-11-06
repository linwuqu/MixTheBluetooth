package com.biosensor.scanner.api

interface ScannerListener {
    fun onScannerReady(hasFlash: Boolean) = Unit

    fun onScanResult(result: ScanResult)

    fun onCodeSelected(result: ScanResult) = Unit

    fun onScannerError(error: ScannerError) = Unit
}
