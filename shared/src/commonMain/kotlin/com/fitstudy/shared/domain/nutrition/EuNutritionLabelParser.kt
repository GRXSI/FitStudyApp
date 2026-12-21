package com.fitstudy.shared.domain.nutrition

import kotlin.math.roundToInt

data class ParsedNutritionPer100(
    val kcal: Int?,
    val proteinGrams: Double?,
    val carbsGrams: Double?,
    val fatGrams: Double?
)

object EuNutritionLabelParser {
    private const val KJ_PER_KCAL = 4.184
    private const val MAX_REASONABLE_VALUE = 100_000.0
    private const val LETTER_CHARS = "A-Za-zÄÖÜäöüßẞ"
    private const val LEFT_BOUNDARY = "(?:^|[^$LETTER_CHARS])"
    private const val RIGHT_BOUNDARY = "(?=$|[^$LETTER_CHARS])"
    private const val VALUE_SEPARATOR = """[:\-–—=]*\s*(?:<|≤|~|≈|ca\.\s*)?"""
    private const val OTHER_UNIT_LOOKAHEAD = """(?!\s*(?:mg|µg|mcg|kj|kcal|%))"""

    private val THOUSANDS_DOT_REGEX = Regex("""^\d{1,3}\.\d{3}$""")
    private val REFERENCE_LINE_REGEX = Regex("referenzmenge", RegexOption.IGNORE_CASE)
    private val SUB_ITEM_PREFIX_REGEX = Regex("""(?:davon|gesättigt|ungesättigt)""", RegexOption.IGNORE_CASE)

    private val ENERGY_STOP =
        """(?!$LEFT_BOUNDARY(?:fett|kohlenhydrate|eiweiß|eiweiss|protein|salz|ballaststoffe)$RIGHT_BOUNDARY)"""

    private val SCOPED_KCAL_REGEX = Regex(
        pattern = """$LEFT_BOUNDARY(?:brennwert|energie)(?:$ENERGY_STOP[\s\S]){0,60}?(\d+(?:[.,]\d+)?)\s*kcal$RIGHT_BOUNDARY""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val ANY_KCAL_REGEX = Regex(
        pattern = """(\d+(?:[.,]\d+)?)\s*kcal$RIGHT_BOUNDARY""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SCOPED_KJ_REGEX = Regex(
        pattern = """$LEFT_BOUNDARY(?:brennwert|energie)(?:$ENERGY_STOP[\s\S]){0,60}?(\d+(?:[.,]\d+)?)\s*kj$RIGHT_BOUNDARY""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val ANY_KJ_REGEX = Regex(
        pattern = """(\d+(?:[.,]\d+)?)\s*kj$RIGHT_BOUNDARY""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val PROTEIN_REGEX = Regex(
        pattern = """$LEFT_BOUNDARY(?:eiweiß|eiweiss|proteine?)$RIGHT_BOUNDARY$VALUE_SEPARATOR(\d+(?:[.,]\d+)?)(?![.,\d])$OTHER_UNIT_LOOKAHEAD(?:\s*g$RIGHT_BOUNDARY)?""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val CARBS_REGEX = Regex(
        pattern = """${LEFT_BOUNDARY}kohlenhydrate?$RIGHT_BOUNDARY$VALUE_SEPARATOR(\d+(?:[.,]\d+)?)(?![.,\d])$OTHER_UNIT_LOOKAHEAD(?:\s*g$RIGHT_BOUNDARY)?""",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val FAT_REGEX = Regex(
        pattern = """${LEFT_BOUNDARY}fett$RIGHT_BOUNDARY$VALUE_SEPARATOR(\d+(?:[.,]\d+)?)(?![.,\d])$OTHER_UNIT_LOOKAHEAD(?:\s*g$RIGHT_BOUNDARY)?""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun parse(rawOcrText: String): ParsedNutritionPer100 {
        val normalized = rawOcrText.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) {
            return ParsedNutritionPer100(null, null, null, null)
        }

        val nonReferenceText = normalized
            .lineSequence()
            .filterNot { REFERENCE_LINE_REGEX.containsMatchIn(it) }
            .joinToString("\n")

        val kcal = extractKcal(nonReferenceText)
        val protein = extractMacro(nonReferenceText, PROTEIN_REGEX)
        val carbs = extractMacro(nonReferenceText, CARBS_REGEX)
        val fat = extractMacro(nonReferenceText, FAT_REGEX)

        return ParsedNutritionPer100(
            kcal = kcal,
            proteinGrams = protein,
            carbsGrams = carbs,
            fatGrams = fat
        )
    }

    private fun extractKcal(text: String): Int? {
        val explicitKcal = SCOPED_KCAL_REGEX.find(text)?.groupValues?.get(1)
            ?.let { parseGermanNumber(it, allowThousandsDot = false) }
            ?: ANY_KCAL_REGEX.find(text)?.groupValues?.get(1)
                ?.let { parseGermanNumber(it, allowThousandsDot = false) }
        if (explicitKcal != null) {
            return explicitKcal.roundToInt()
        }

        val kjValue = SCOPED_KJ_REGEX.find(text)?.groupValues?.get(1)
            ?.let { parseGermanNumber(it, allowThousandsDot = true) }
            ?: ANY_KJ_REGEX.find(text)?.groupValues?.get(1)
                ?.let { parseGermanNumber(it, allowThousandsDot = true) }
        return kjValue?.let { (it / KJ_PER_KCAL).roundToInt() }
    }

    private fun extractMacro(text: String, regex: Regex): Double? {
        for (match in regex.findAll(text)) {
            val start = match.range.first
            val sameLinePrefix = if (start == 0 || text[start] == '\n') {
                ""
            } else {
                val lineStart = text.lastIndexOf('\n', startIndex = start - 1).let { idx ->
                    if (idx == -1) 0 else idx + 1
                }
                text.substring(lineStart, start)
            }
            if (SUB_ITEM_PREFIX_REGEX.containsMatchIn(sameLinePrefix)) {
                continue
            }
            val parsed = parseGermanNumber(match.groupValues[1], allowThousandsDot = false)
            if (parsed != null) {
                return parsed
            }
        }
        return null
    }

    private fun parseGermanNumber(raw: String, allowThousandsDot: Boolean): Double? {
        val cleaned = when {
            raw.contains(',') && raw.contains('.') -> raw.replace(".", "").replace(',', '.')
            raw.contains(',') -> raw.replace(',', '.')
            allowThousandsDot && THOUSANDS_DOT_REGEX.matches(raw) -> raw.replace(".", "")
            else -> raw
        }
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 && it <= MAX_REASONABLE_VALUE }
    }
}
