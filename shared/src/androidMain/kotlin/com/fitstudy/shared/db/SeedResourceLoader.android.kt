package com.fitstudy.shared.db

internal actual fun loadSeedResource(resourcePath: String): String {
    val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(resourcePath)
        ?: object {}.javaClass.classLoader?.getResourceAsStream(resourcePath)
        ?: error("Seed resource not found in Android resources: $resourcePath")
    return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
}
