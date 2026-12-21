package com.fitstudy.shared.db

internal actual fun loadSeedResource(resourcePath: String): String {
    val normalized = resourcePath.removePrefix("/")
    val stream = FitStudyDatabase::class.java.classLoader?.getResourceAsStream(normalized)
        ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(normalized)
        ?: error("Seed resource not found in Android resources: $normalized")
    return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
}
