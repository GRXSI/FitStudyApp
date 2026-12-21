package com.fitstudy.shared.db

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

@OptIn(ExperimentalForeignApi::class)
internal actual fun loadSeedResource(resourcePath: String): String {
    val normalized = resourcePath.removePrefix("/")
    val lastSlash = normalized.lastIndexOf('/')
    val directory = if (lastSlash >= 0) normalized.substring(0, lastSlash) else null
    val fileName = if (lastSlash >= 0) normalized.substring(lastSlash + 1) else normalized
    val lastDot = fileName.lastIndexOf('.')
    val name = if (lastDot >= 0) fileName.substring(0, lastDot) else fileName
    val extension = if (lastDot >= 0) fileName.substring(lastDot + 1) else null

    val path = NSBundle.mainBundle.pathForResource(
        name = name,
        ofType = extension,
        inDirectory = directory
    ) ?: error("Seed resource not found in iOS bundle: $resourcePath")

    return NSString.stringWithContentsOfFile(
        path = path,
        encoding = NSUTF8StringEncoding,
        error = null
    ) ?: error("Failed to read seed resource from iOS bundle: $resourcePath")
}
