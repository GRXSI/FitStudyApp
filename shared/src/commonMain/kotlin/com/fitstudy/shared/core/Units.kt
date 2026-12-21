package com.fitstudy.shared.core

enum class CanonicalUnit {
    GRAM,
    MILLILITER,
    PIECE
}

fun convertToGrams(
    amount: Double,
    unit: CanonicalUnit,
    gramsPerPiece: Double?,
    densityGPerMl: Double = 1.0
): Double {
    require(amount.isFinite() && amount >= 0.0) {
        "Amount must be finite and non-negative, got $amount"
    }
    return when (unit) {
        CanonicalUnit.GRAM -> amount
        CanonicalUnit.MILLILITER -> {
            require(densityGPerMl.isFinite() && densityGPerMl > 0.0) {
                "densityGPerMl must be finite and positive, got $densityGPerMl"
            }
            amount * densityGPerMl
        }
        CanonicalUnit.PIECE -> {
            require(gramsPerPiece != null && gramsPerPiece.isFinite() && gramsPerPiece > 0.0) {
                "gramsPerPiece must be finite and positive for PIECE unit, got $gramsPerPiece"
            }
            amount * gramsPerPiece
        }
    }
}
