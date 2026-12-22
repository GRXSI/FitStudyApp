# FitStudy — Vollständiges Projekt-Übergabedokument (Stand: v2.1.0)

Dieses Dokument enthält den kompletten Kontext zum **FitStudy**-Projekt, damit in einem neuen Chat nahtlos weitergearbeitet werden kann.

---

## 1. Projekt-Steckbrief

| Eigenschaft | Wert |
|---|---|
| **App-Name (vorläufig)** | `FitStudy` *(Umbenennung vor Google Play Store Release geplant)* |
| **Lokaler Projektpfad** | `C:\Users\Ammar Alassi\Desktop\FitStudyApp` |
| **GitHub-Repository** | `https://github.com/GRXSI/FitStudyApp.git` |
| **Aktiver Branch & Stand** | `feat/v2.0-pure-fitness-ai` · Basis-Commit `26de00f` |
| **Aktuelle Version** | `v2.1.0` (`versionCode = 4`) |
| **Signierte Test-APK** | `C:\Users\Ammar Alassi\Desktop\FitStudyApp\composeApp\build\outputs\apk\debug\composeApp-debug.apk` |
| **Zielplattform** | Android zuerst (`minSdk 26`, `targetSdk 35`), iOS per KMP vorbereitet (`iosMain`-Stubs vorhanden) |
| **Sprache & Einheiten** | Deutsch (DACH), metrisch (`kg`, `cm`, `ml`, `kcal`), mehrsprachige Essenssuche inkl. Arabisch (`مقلوبة`, `فتوش` usw.) |
| **Altersfreigabe** | Ab **16 Jahren** (streng geprüft bei Onboarding & Profil-Bearbeitung) |

---

## 2. Produktvision & Entwicklungshistorie

- **v1.0 (`feat/phase-1-mvp`, `83a433a`):** Offline-First KMP-Grundgerüst mit Room + FTS5, Kalorien-/Makrorechner, Wasser, Workouts, US-Navy-KFA, privatem Fortschrittsfoto-Tresor (`private_vault/` + Ghost-Overlay + Vorher/Nachher-Slider), Biometrie-Sperre und AES-256-GCM-Backup.
- **v1.1 (`feat/v1.1-pro-ui-live-ai`, `1ce502b`):** Dunkles Athlete-UI, echte **Live-Trainingssession** (Stoppuhr, Live-MET-Kalorienverbrauch vs. heute gegessen vs. Netto, Foreground Service), Schlaf-Korrektur-Fix (überschreibt Nachtschlaf statt addieren + separate Powernaps), ML Kit Live-Scanner (Barcode + EU-Nährwertetikett) + Open Food Facts + Vorrat/Einkaufsliste, On-Device ML Kit Pose-AI-Wiederholungszähler.
- **v2.0 (`feat/v2.0-pure-fitness-ai`, `0659ecf`):**
  - **100 % Fokus auf Fitness** (Lernbereich aus der UI entfernt; alte `study_*`-Tabellen non-destruktiv in Room v3 behalten).
  - **Weltküche-Essenserkennung** (Kamera-Foto, Galerie, Freitext + **64+ Offline-Gerichte** aus syrischer, arabischer/levantinischer, türkischer, deutscher/DACH-, europäischer & asiatischer Küche, durchsuchbar auf Deutsch, Umschrift & Arabisch).
  - **Personalisierter Essensplan** (1/3/7 Tage, Küchen, Halal/Vegan/Vegetarisch/High-Protein/Low-Carb/Laktosefrei/Glutenfrei, Budget/Zeit, Offline-Fallback, 1-Tap Loggen & Einkaufsliste).
  - **6 verifizierte Trainingspläne (Gym & Home)** + **100 % offline animierte 2-Phasen-Übungsskizzen** (`Startposition ↔ Ausführung`, Muskel-Highlights, 3 Technik-Punkte, Fehler-Warnung) + ephemerer 1-Tap-Übungstausch in Live-Sessions.
  - **Neuer `Analyse`-Tab** (UltraFit360- & MacroFactor-inspiriert): Adaptiver TDEE-Coach (offline), 30-Tage-Gewichtstrend, 7-Tage-Muskelvolumen, Wochen-Check-in, **Opt-in KI-Bodyanalyse per Foto**, **KI-Fitness-Coach Chat** + kostenloser **1-Tap „An ChatGPT senden / kopieren“**.
  - **Duale KI-Anbindung:** Google Gemini (Interactions API `Api-Revision: 2026-05-20`) & OpenAI/ChatGPT API.
- **v2.1 (`26de00f`):**
  - Eigenes kostenloses **Cloudflare-Workers-KI-Backend** unter `backend/fitstudy-ai-proxy/`.
  - **FitStudy Cloud** als neuer App-Standard: Sofort ohne API-Key nutzbar (**Gast-Modus: 5 Gratis-Scans/Tag** via zufälliger UUID) oder optionaler **Google-Login (10 Gratis-Scans/Tag)** via OAuth2-Deep-Link (`fitstudy://auth/callback`). Eigene Gemini-/OpenAI-Keys bleiben als Experten-Option erhalten.

---

## 3. Tech-Stack & Projektstruktur

### App (`shared/` + `composeApp/`)
- **Kotlin Multiplatform + Compose Multiplatform (Material 3)**
- **Datenbank:** Room KMP (`version = 3`, `MIGRATION_1_2`, `MIGRATION_2_3`), `BundledSQLiteDriver` mit FTS5-Volltextsuche (`shared/schemas/com.fitstudy.shared.db.FitStudyDatabase/3.json`).
- **DI & Netzwerk:** Koin (`AppModule.kt`, `AndroidAppModule.kt`), Ktor Client, Kotlinx Serialization, Kotlinx Datetime.
- **Android-Nativ:** CameraX, ML Kit (Barcode, Text Recognition, Pose Detection), BiometricPrompt, WorkManager (Trink-Erinnerung), Foreground Service (Live-Training & Timer), `AndroidKeyStore` AES-256-GCM (`AndroidAiConfigStore.kt`).

### Wichtige Dateien in der App
- **Navigation & State:**
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/FitStudyApp.kt` (5 Tabs: `Heute · Ernährung · Training · Analyse · Profil`)
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/FitStudyRootStateHolder.kt`
  - `composeApp/src/androidMain/kotlin/com/fitstudy/app/android/MainActivity.kt` (Kamera/Galerie-Downsampling + EXIF-Rotation, `FLAG_SECURE`, ChatGPT-Share, `fitstudy://auth/callback`)
- **Screens & UI-Komponenten:**
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/today/TodayScreen.kt`
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/nutrition/NutritionScreen.kt` (`Tagebuch · KI-Scan · Essensplan · Vorrat & Einkauf`)
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/training/TrainingScreen.kt`
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/analytics/AnalyticsScreen.kt` (`Check-in & TDEE · KI-Bodyanalyse · KI-Coach`)
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/profile/ProfileBodyScreen.kt`
  - `composeApp/src/commonMain/kotlin/com/fitstudy/app/ui/components/ExerciseFormSketch.kt` (19 animierte 2-Phasen-Übungs-Blueprints)
- **Domain, KI & Daten (`shared/`):**
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/db/FitStudyDatabase.kt` & `SeedDataLoader.kt`
  - `shared/src/commonMain/resources/seed/world_cuisine_dishes.json` (64+ Gerichte) & `verified_workout_programs.json` (6 Pläne)
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/ports/AiConfigStore.kt` & `FitnessAiPort.kt`
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/domain/ai/GeminiFitnessAiClient.kt` (FitStudy Cloud + Gemini Interactions + OpenAI)
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/domain/analytics/AdaptiveTdeeEngine.kt`, `WeeklyCheckInEngine.kt`, `AnalyticsRepository.kt`
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/domain/nutrition/OfflineMealPlanGenerator.kt`, `MealPlanRepository.kt`
  - `shared/src/commonMain/kotlin/com/fitstudy/shared/domain/training/WorkoutProgramRepository.kt`, `ExerciseBlueprintResolver.kt`

### Backend (`backend/fitstudy-ai-proxy/`)
- **Plattform:** Cloudflare Workers (TypeScript, `wrangler.jsonc`, `compatibility_date: "2026-08-27"`, `nodejs_compat`, Logs & Traces aktiv).
- **Dateien:** `src/index.ts`, `src/auth.ts` (HMAC-SHA256 Sessions + Google JWKS RS256), `src/quota.ts` (KV Tageslimits, 48h TTL), `src/gemini.ts` (Gemini Interactions API), `test/worker.test.ts` (`@cloudflare/vitest-plugin`), `deploy-fitstudy-proxy.ps1`.
- **Endpunkte:** `GET /v1/health`, `GET /v1/quota`, `GET /v1/auth/google/start`, `GET /v1/auth/google/callback`, `POST /v1/auth/google`, `POST /v1/ai/{food-photo,food-text,meal-plan,body-analysis,coach}`.
- **Cloudflare-Konto:** `ammarassi16@gmail.com` (Account-ID `50201c90d025b062bcc8af78305b658c`).

---

## 4. Kritische Sicherheits-, Datenschutz- & Compliance-Regeln (IMMER EINHALTEN!)

1. **16+ Alters-Gate:** Geburtsdatum startet im Onboarding leer; unter 16 Jahren wird blockiert (Onboarding & Profil-Bearbeitung).
2. **Altersgestufte Kalorien-Untergrenzen:**
   - **16–17 Jahre:** Mindestens `1800 kcal` (m) / `1500 kcal` (w), max. `300 kcal` Defizit.
   - **18+ Jahre:** Mindestens `1500 kcal` (m) / `1200 kcal` (w), max. `500 kcal` Defizit.
   - Gilt in `CalorieMacroCalculator` **und** `AdaptiveTdeeEngine`. Akzeptiertes `adaptiveKcalOverride` wird bei Ziel-/Aktivitäts-/>2-kg-Änderung im Profil-Editor automatisch zurückgesetzt.
3. **Private Fotos (`private_vault/`):**
   - Niemals über `FileProvider` teilen, niemals in der Galerie anzeigen (`.nomedia`), **niemals** an eine KI hochladen.
   - Opt-in KI-Bodyanalyse nutzt nur frische Kamera-/Galerie-Fotos nach expliziter Einwilligung; Temp-Dateien in `cacheDir/exports/` werden im `finally` gelöscht; gespeichert wird nur der Text-Bericht.
4. **App-Sperre & `FLAG_SECURE`:**
   - `BODY_ONLY` sperrt sowohl `Profil & Körper` als auch `Analyse → KI-Bodyanalyse` (inkl. Biometrie-Wiederentsperrung nach Rückkehr aus externer Kamera/Galerie; `bodyAnalyses` & Foto-Bytes werden bei `onAppBackgrounded()` geleert).
   - `FLAG_SECURE` ist aktiv bei `PROFILE_BODY`, `KI-Bodyanalyse`, `Ghost-Kamera` und `lockMode != OFF`.
5. **Secrets & Exporte:**
   - Niemals API-Keys oder Session-Tokens hardcoden, in SQLite speichern oder in `.fsbk`-Backups / JSON-/CSV-Exporte / ChatGPT-Share-Prompts schreiben.
   - `AndroidAiConfigStore` verschlüsselt mit `AndroidKeyStore` AES-256-GCM; `fitstudy_ai_secure_prefs.xml` und `fitstudy_oauth_temp.xml` sind in `data_extraction_rules.xml` von Cloud-Backup & Device-Transfer ausgeschlossen.
   - `ai_body_analyses` & `ai_coach_messages` sind von Klartext-JSON/CSV-Exporten ausgeschlossen.
6. **Technische Hygiene:** Keine AGPL-Abhängigkeiten; `CancellationException` in Coroutines immer weiterwerfen; auf Windows PowerShell 5.1 `;` statt `&&` nutzen.

---

## 5. Verifizierte Build- & Test-Befehle (Windows PowerShell 5.1)

### Android & KMP (aktuell: **90 / 90 Tests grün**)
```powershell
Set-Location 'C:\Users\Ammar Alassi\Desktop\FitStudyApp'
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:ANDROID_HOME = 'C:\Users\Ammar Alassi\AppData\Local\Android\Sdk'
.\gradlew.bat :shared:jvmTest :composeApp:testDebugUnitTest :composeApp:assembleDebug --rerun-tasks --console=plain
```

### Cloudflare Worker (aktuell: **6 / 6 Vitest-Runtime-Tests grün**, Node `v22.16.0`, `wrangler 4.45.0`)
```powershell
Set-Location 'C:\Users\Ammar Alassi\Desktop\FitStudyApp\backend\fitstudy-ai-proxy'
npm run typegen
npm run typecheck
npm test
npx wrangler deploy --dry-run
```

---

## 6. Offene nächste Schritte (Roadmap)

1. **Cloudflare Worker live deployen (~1 Minute):**
   - `powershell -ExecutionPolicy Bypass -File "C:\Users\Ammar Alassi\Desktop\FitStudyApp\backend\fitstudy-ai-proxy\deploy-fitstudy-proxy.ps1"` ausführen (legt `QUOTA_KV` an, setzt `SESSION_SECRET` & `GEMINI_API_KEY`, deployt live).
   - Die erzeugte URL (`https://fitstudy-ai-proxy.<dein-name>.workers.dev`) als festen Standard in `AiConfigStore.kt` (`AiProviderKind.FITSTUDY_CLOUD.defaultEndpoint`) eintragen und APK neu bauen.
2. **Optional: Google-Login im Worker freischalten (10 Scans/Tag):**
   - Kostenlose Google Cloud OAuth 2.0 Web-Client-ID anlegen (Redirect-URI: `https://fitstudy-ai-proxy.<dein-name>.workers.dev/v1/auth/google/callback`) und per `npx wrangler secret put GOOGLE_CLIENT_ID` & `GOOGLE_CLIENT_SECRET` setzen.
3. **Echter Handy-Test & Feinschliff:**
   - `composeApp-debug.apk` auf Android-Handy testen (Weltküche-Scan, Essensplan, Trainingspläne + Skizzen, Live-Session, TDEE, Bodyanalyse, ChatGPT-Share) und gefundenes Feedback einarbeiten.
4. **GitHub PR mergen:**
   - `feat/v2.0-pure-fitness-ai` in `main` mergen (`https://github.com/GRXSI/FitStudyApp/pull/new/feat/v2.0-pure-fitness-ai`).
5. **Vor Play-Store-Release:**
   - Finalen App-Namen + `applicationId` festlegen (weg von `FitStudy`), eigenes Release-Signatur-Keystore erstellen (`.aab`), Datenschutzerklärung & Play-Store-Assets vorbereiten, später iOS-App auf Basis von `shared/` & `composeApp/` fertigstellen.

---

## 7. Copy-Paste-Startprompt für einen neuen Chat

> Wir arbeiten weiter an meiner Fitness-App **FitStudy** (Kotlin Multiplatform + Compose Multiplatform Android/iOS + Cloudflare Workers KI-Backend) im Ordner `C:\Users\Ammar Alassi\Desktop\FitStudyApp` (GitHub: `https://github.com/GRXSI/FitStudyApp.git`, Branch `feat/v2.0-pure-fitness-ai`, Stand `v2.1.0`).  
> Bitte lies zuerst `C:\Users\Ammar Alassi\Desktop\FitStudyApp\docs\PROJECT_HANDOFF.md` komplett durch, damit du den exakten Architektur-, Sicherheits-, Test- und Deployment-Stand kennst. Antworte auf Deutsch. Danach möchte ich als Nächstes: **[hier dein nächstes Ziel eintragen, z. B. „den Cloudflare Worker live fertig einrichten und testen“ / „Feedback aus meinem Handy-Test umsetzen“ / „App umbenennen und Play-Store-Release vorbereiten“]**.
