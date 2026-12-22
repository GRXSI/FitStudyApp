package com.fitstudy.shared.domain.training

import com.fitstudy.shared.db.ExerciseEntity

enum class ExerciseBlueprintType(val labelDe: String) {
    SQUAT("Kniebeuge-Muster"),
    DEADLIFT("Hüftbeuge / Kreuzheben"),
    BENCH_PRESS("Flachbank-Druck"),
    INCLINE_PRESS("Schrägbank-Druck"),
    OVERHEAD_PRESS("Überkopf-Druck"),
    BARBELL_ROW("Vorgebeugtes Rudern"),
    CABLE_ROW("Sitzendes Rudern"),
    PULL_UP("Vertikaler Zug (Klimmzug)"),
    LAT_PULLDOWN("Latzug"),
    PUSH_UP("Liegestütz"),
    DIP("Dips"),
    LUNGE("Ausfallschritt / Einbeinig"),
    HIP_THRUST("Hüftstreckung (Hip Thrust)"),
    LATERAL_RAISE("Seitheben"),
    BICEP_CURL("Bizeps-Beugung"),
    TRICEP_EXTENSION("Trizeps-Streckung"),
    PLANK_CORE("Rumpf / Core-Spannung"),
    CARDIO_ENDURANCE("Ausdauer / Kondition"),
    MOBILITY_STRETCH("Mobilität & Dehnung")
}

data class ExerciseBlueprintSpec(
    val type: ExerciseBlueprintType,
    val primaryMusclesDe: List<String>,
    val secondaryMusclesDe: List<String>,
    val cuesDe: List<String>,
    val mistakeWarningDe: String
)

/**
 * Deterministically maps every seeded or custom exercise to a 2-phase biomechanical form blueprint,
 * target muscles, 3 clear German coaching cues, and a common mistake warning (100 % offline).
 */
object ExerciseBlueprintResolver {

    fun resolve(exercise: ExerciseEntity): ExerciseBlueprintSpec {
        val type = resolveType(exercise)
        return specFor(type, exercise)
    }

    private fun resolveType(exercise: ExerciseEntity): ExerciseBlueprintType {
        val cid = exercise.canonicalId.orEmpty().lowercase()
        val name = exercise.name.lowercase()
        val cat = exercise.category.uppercase()

        return when {
            cid.contains("kniebeuge") && !cid.contains("bulgarische") -> ExerciseBlueprintType.SQUAT
            cid.contains("beinpresse") || cid.contains("beinstrecker") -> ExerciseBlueprintType.SQUAT
            cid.contains("kreuzheben") || cid.contains("beinbeuger") -> ExerciseBlueprintType.DEADLIFT
            cid.contains("schraegbank") -> ExerciseBlueprintType.INCLINE_PRESS
            cid.contains("bankdruecken") -> ExerciseBlueprintType.BENCH_PRESS
            cid.contains("schulterdruecken") -> ExerciseBlueprintType.OVERHEAD_PRESS
            cid.contains("langhantelrudern") || cid.contains("kurzhantelrudern") -> ExerciseBlueprintType.BARBELL_ROW
            cid.contains("kabelrudern") || cid.contains("face_pulls") -> ExerciseBlueprintType.CABLE_ROW
            cid.contains("klimmzuege") -> ExerciseBlueprintType.PULL_UP
            cid.contains("latzug") -> ExerciseBlueprintType.LAT_PULLDOWN
            cid.contains("liegestuetze") || cid.contains("burpees") -> ExerciseBlueprintType.PUSH_UP
            cid.contains("dips") -> ExerciseBlueprintType.DIP
            cid.contains("ausfallschritte") || cid.contains("bulgarische") || cid.contains("wadenheben") -> ExerciseBlueprintType.LUNGE
            cid.contains("hip_thrust") -> ExerciseBlueprintType.HIP_THRUST
            cid.contains("seitheben") -> ExerciseBlueprintType.LATERAL_RAISE
            cid.contains("bizeps") -> ExerciseBlueprintType.BICEP_CURL
            cid.contains("trizeps") -> ExerciseBlueprintType.TRICEP_EXTENSION
            cid.contains("planke") || cid.contains("seitstuetz") || cid.contains("crunches") ||
                cid.contains("beinheben") || cid.contains("mountain_climbers") || cid.contains("superman") -> ExerciseBlueprintType.PLANK_CORE
            cat == "ENDURANCE_MANUAL" || cid.startsWith("de.ex.end.") -> ExerciseBlueprintType.CARDIO_ENDURANCE
            cat == "MOBILITY" || cid.startsWith("de.ex.mob.") -> ExerciseBlueprintType.MOBILITY_STRETCH
            // Fallback heuristics for custom exercises
            name.contains("squat") || name.contains("kniebeuge") -> ExerciseBlueprintType.SQUAT
            name.contains("deadlift") || name.contains("kreuzheben") -> ExerciseBlueprintType.DEADLIFT
            name.contains("schräg") -> ExerciseBlueprintType.INCLINE_PRESS
            name.contains("bank") || name.contains("brust") -> ExerciseBlueprintType.BENCH_PRESS
            name.contains("schulterdrück") || name.contains("press") -> ExerciseBlueprintType.OVERHEAD_PRESS
            name.contains("ruder") || name.contains("row") -> ExerciseBlueprintType.BARBELL_ROW
            name.contains("klimmzug") || name.contains("pull") -> ExerciseBlueprintType.PULL_UP
            name.contains("lat") -> ExerciseBlueprintType.LAT_PULLDOWN
            name.contains("liegestütz") || name.contains("push") -> ExerciseBlueprintType.PUSH_UP
            name.contains("dip") -> ExerciseBlueprintType.DIP
            name.contains("ausfall") || name.contains("lunge") -> ExerciseBlueprintType.LUNGE
            name.contains("hip") || name.contains("gesäß") -> ExerciseBlueprintType.HIP_THRUST
            name.contains("seitheb") -> ExerciseBlueprintType.LATERAL_RAISE
            name.contains("curl") || name.contains("bizeps") -> ExerciseBlueprintType.BICEP_CURL
            name.contains("trizeps") -> ExerciseBlueprintType.TRICEP_EXTENSION
            name.contains("plank") || name.contains("bauch") || name.contains("core") -> ExerciseBlueprintType.PLANK_CORE
            else -> ExerciseBlueprintType.SQUAT
        }
    }

    private fun specFor(type: ExerciseBlueprintType, exercise: ExerciseEntity): ExerciseBlueprintSpec = when (type) {
        ExerciseBlueprintType.SQUAT -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Quadrizeps", "Gesäß"),
            secondaryMusclesDe = listOf("Rumpf", "Unterer Rücken"),
            cuesDe = listOf(
                "Füße schulterbreit, Zehen leicht nach außen drehen.",
                "Brust stolz halten und Hüfte kontrolliert nach hinten-unten senken.",
                "Aus dem gesamten Fuß kraftvoll aufrichten, Knie in Zehenrichtung."
            ),
            mistakeWarningDe = "Vermeide nach innen kippende Knie und abhebende Fersen."
        )
        ExerciseBlueprintType.DEADLIFT -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Beinbeuger", "Gesäß", "Rückenstrecker"),
            secondaryMusclesDe = listOf("Latissimus", "Unterarme"),
            cuesDe = listOf(
                "Stange nah an den Schienbeinen und Oberschenkeln führen.",
                "Rumpf fest anspannen, Wirbelsäule neutral halten.",
                "Hüfte kraftvoll nach vorn strecken statt ins Hohlkreuz zu ziehen."
            ),
            mistakeWarningDe = "Keinen runden unteren Rücken beim Anheben riskieren."
        )
        ExerciseBlueprintType.BENCH_PRESS -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Brust"),
            secondaryMusclesDe = listOf("Trizeps", "Vordere Schulter"),
            cuesDe = listOf(
                "Schulterblätter zusammen und nach unten auf die Bank ziehen.",
                "Ellbogen im ca. 45°-Winkel kontrolliert bis zur Brust absenken.",
                "Füße fest am Boden verankern und stabil nach oben drücken."
            ),
            mistakeWarningDe = "Stange nicht von der Brust abfedern und Ellbogen nicht auf 90° abspreizen."
        )
        ExerciseBlueprintType.INCLINE_PRESS -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Obere Brust"),
            secondaryMusclesDe = listOf("Vordere Schulter", "Trizeps"),
            cuesDe = listOf(
                "Bank auf 25–35° einstellen, Schultern tief verankern.",
                "Hanteln kontrolliert neben die obere Brust absenken.",
                "Ohne Zusammenknallen der Hanteln sauber nach oben drücken."
            ),
            mistakeWarningDe = "Bank nicht zu steil stellen (>45° verlagert die Last stark auf die Schulter)."
        )
        ExerciseBlueprintType.OVERHEAD_PRESS -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Schultern"),
            secondaryMusclesDe = listOf("Trizeps", "Rumpf"),
            cuesDe = listOf(
                "Gesäß und Bauch fest anspannen für eine stabile Basis.",
                "Stange senkrecht am Gesicht vorbei über den Kopf drücken.",
                "Am höchsten Punkt Schultern aktiv stabilisieren, langsam senken."
            ),
            mistakeWarningDe = "Kein starkes Hohlkreuz durch Ausweichen nach hinten."
        )
        ExerciseBlueprintType.BARBELL_ROW -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Mittlerer Rücken", "Latissimus"),
            secondaryMusclesDe = listOf("Bizeps", "Hintere Schulter"),
            cuesDe = listOf(
                "Oberkörper stabil vorbeugen, Rücken komplett gerade halten.",
                "Ellbogen eng nach hinten Richtung Hüfte ziehen.",
                "Schulterblätter oben kurz zusammenführen, kontrolliert strecken."
            ),
            mistakeWarningDe = "Kein Schwungholen aus dem unteren Rücken."
        )
        ExerciseBlueprintType.CABLE_ROW -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Rücken", "Hintere Schulter"),
            secondaryMusclesDe = listOf("Bizeps"),
            cuesDe = listOf(
                "Aufrecht sitzen, Brust stolz, Schultern unten halten.",
                "Griff kontrolliert zum Bauch bzw. Richtung Gesicht (Face Pulls) ziehen.",
                "Endposition 1 Sekunde halten und sauber nachgeben."
            ),
            mistakeWarningDe = "Oberkörper nicht mit Schwung weit nach hinten werfen."
        )
        ExerciseBlueprintType.PULL_UP -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Latissimus", "Oberer Rücken"),
            secondaryMusclesDe = listOf("Bizeps", "Rumpf"),
            cuesDe = listOf(
                "Aus dem aktiven Hang starten (Schultern weg von den Ohren).",
                "Brust zur Stange ziehen, Ellbogen Richtung Rippen führen.",
                "Langsam und kontrolliert bis in die volle Streckung absenken."
            ),
            mistakeWarningDe = "Kein Beinschwung und keine halben Wiederholungen."
        )
        ExerciseBlueprintType.LAT_PULLDOWN -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Latissimus"),
            secondaryMusclesDe = listOf("Bizeps", "Rautenmuskel"),
            cuesDe = listOf(
                "Oberschenkel stabil unter das Polster klemmen, leicht zurücklehnen.",
                "Stange kontrolliert bis zum oberen Brustbein ziehen.",
                "Schulterblätter bewusst nach unten ziehen und langsam strecken."
            ),
            mistakeWarningDe = "Stange niemals hinter den Nacken ziehen."
        )
        ExerciseBlueprintType.PUSH_UP -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Brust", "Trizeps"),
            secondaryMusclesDe = listOf("Vordere Schulter", "Rumpf"),
            cuesDe = listOf(
                "Körper von Kopf bis Ferse als gerade Linie spannen.",
                "Ellbogen ca. 45° nach hinten führen, Brust knapp über den Boden senken.",
                "Kraftvoll hochdrücken ohne die Hüfte durchhängen zu lassen."
            ),
            mistakeWarningDe = "Hüfte darf weder durchhängen noch als Dach nach oben zeigen."
        )
        ExerciseBlueprintType.DIP -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Brust", "Trizeps"),
            secondaryMusclesDe = listOf("Vordere Schulter"),
            cuesDe = listOf(
                "Schultern aktiv nach unten drücken, Rumpf anspannen.",
                "Kontrolliert absenken, bis die Oberarme etwa waagerecht sind.",
                "Sauber hochdrücken ohne ruckartiges Einrasten der Ellbogen."
            ),
            mistakeWarningDe = "Nicht zu tief in die Schulterkapsel fallen lassen."
        )
        ExerciseBlueprintType.LUNGE -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Quadrizeps", "Gesäß"),
            secondaryMusclesDe = listOf("Beinbeuger", "Waden"),
            cuesDe = listOf(
                "Aufrechter Oberkörper, kontrollierter Schritt nach vorn.",
                "Hinteres Knie senkrecht Richtung Boden absenken.",
                "Über die vordere Ferse stabil wieder nach oben drücken."
            ),
            mistakeWarningDe = "Vorderes Knie stabil über dem Fuß halten, nicht nach innen kippen."
        )
        ExerciseBlueprintType.HIP_THRUST -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Gesäß"),
            secondaryMusclesDe = listOf("Beinbeuger", "Rumpf"),
            cuesDe = listOf(
                "Schulterblätter sicher an der Bankkante anlegen, Kinn leicht zur Brust.",
                "Hüfte kräftig bis zur geraden Linie anheben und Gesäß oben 1s anspannen.",
                "Schienbeine stehen am oberen Punkt möglichst senkrecht."
            ),
            mistakeWarningDe = "Nicht über den unteren Rücken überstrecken."
        )
        ExerciseBlueprintType.LATERAL_RAISE -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Seitliche Schulter"),
            secondaryMusclesDe = listOf("Trapezmuskel"),
            cuesDe = listOf(
                "Leicht gebeugte Ellbogen seitlich in der Schulterebene anheben.",
                "Nur bis Schulterhöhe führen, Schultern entspannt tief lassen.",
                "Langsam und kontrolliert gegen die Schwerkraft absenken."
            ),
            mistakeWarningDe = "Kein Schwung aus dem Oberkörper und kein Hochziehen der Schultern."
        )
        ExerciseBlueprintType.BICEP_CURL -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Bizeps"),
            secondaryMusclesDe = listOf("Unterarme"),
            cuesDe = listOf(
                "Oberarme ruhig neben dem Oberkörper fixieren.",
                "Hanteln sauber bis zur vollen Beugung nach oben führen.",
                "Kontrolliert absenken bis die Arme fast gestreckt sind."
            ),
            mistakeWarningDe = "Ellbogen nicht nach vorn schwingen und keinen Rücken-Schwung nutzen."
        )
        ExerciseBlueprintType.TRICEP_EXTENSION -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Trizeps"),
            secondaryMusclesDe = listOf("Unterarme"),
            cuesDe = listOf(
                "Oberarme fest am Körper fixieren, leicht vorgebeugter Stand.",
                "Unterarme bis zur vollständigen Streckung nach unten drücken.",
                "Nur bis ca. 90° kontrolliert zurückführen, Spannung halten."
            ),
            mistakeWarningDe = "Schultern nicht nach vorn einrunden oder Körpergewicht auf den Griff legen."
        )
        ExerciseBlueprintType.PLANK_CORE -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Rumpf (Core)", "Bauch"),
            secondaryMusclesDe = listOf("Gesäß", "Schultern"),
            cuesDe = listOf(
                "Becken leicht einrollen, Bauch und Gesäß aktiv anspannen.",
                "Ruhig und gleichmäßig durch die Nase weiteratmen.",
                "Kopf in Verlängerung der Wirbelsäule halten."
            ),
            mistakeWarningDe = "Sobald der untere Rücken durchhängt, Satz sauber beenden."
        )
        ExerciseBlueprintType.CARDIO_ENDURANCE -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf("Herz-Kreislauf", "Beine"),
            secondaryMusclesDe = listOf("Rumpf"),
            cuesDe = listOf(
                "Mit 5 Minuten lockerem Warm-up einsteigen.",
                "Gleichmäßigen Atemrhythmus und aufrechte Haltung halten.",
                "Tempo sauber an dein Ziel (Grundlage vs. Intervall) anpassen."
            ),
            mistakeWarningDe = "Zu schneller Start führt früh zu Übersäuerung – konstant pacen."
        )
        ExerciseBlueprintType.MOBILITY_STRETCH -> ExerciseBlueprintSpec(
            type = type,
            primaryMusclesDe = listOf(exercise.primaryMuscle),
            secondaryMusclesDe = listOf("Gelenke & Faszien"),
            cuesDe = listOf(
                "Langsam und ohne Wippen in die Dehnung hineingehen.",
                "Tief und ruhig ausatmen, um Muskelspannung zu lösen.",
                "Nur bis zu einem angenehmen Zug gehen, niemals in stechenden Schmerz."
            ),
            mistakeWarningDe = "Keine ruckartigen Bewegungen bei kalter Muskulatur."
        )
    }
}
