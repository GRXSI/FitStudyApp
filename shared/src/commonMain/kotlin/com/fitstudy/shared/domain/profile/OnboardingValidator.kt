package com.fitstudy.shared.domain.profile

import kotlinx.datetime.LocalDate

object OnboardingValidator {
    private const val MIN_AGE_YEARS = 16

    fun validateAge(birthDate: LocalDate, today: LocalDate): AgeCheckResult {
        if (birthDate > today) {
            return AgeCheckResult.RejectedUnderage()
        }
        val ageYears = calculateAgeYears(birthDate, today)
        return if (ageYears < MIN_AGE_YEARS) {
            AgeCheckResult.RejectedUnderage()
        } else {
            AgeCheckResult.Allowed(ageYears)
        }
    }

    internal fun calculateAgeYears(birthDate: LocalDate, today: LocalDate): Int {
        var age = today.year - birthDate.year
        val birthdayNotYetReached = today.monthNumber < birthDate.monthNumber ||
            (today.monthNumber == birthDate.monthNumber && today.dayOfMonth < birthDate.dayOfMonth)
        if (birthdayNotYetReached) {
            age--
        }
        return age
    }
}
