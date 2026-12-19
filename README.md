# OneX — Android application

**OneX** is the Android client for the OneX platform. It provides a secure mobile interface for account access, profile and device management, financial account features, transaction history, and the authenticated in-app notification inbox.

The application is built with **Java and Android XML layouts**. Its interface is available in English and French.

## Contents

- [Overview](#overview)
- [Main capabilities](#main-capabilities)
- [Technology stack](#technology-stack)
- [Requirements](#requirements)
- [Getting started](#getting-started)
- [Build commands](#build-commands)
- [Project structure](#project-structure)
- [API configuration](#api-configuration)
- [Permissions and security](#permissions-and-security)
- [Notifications and synchronization](#notifications-and-synchronization)
- [Localization](#localization)
- [Build and verification notes](#build-and-verification-notes)
- [License](#license)
- [Présentation en français](#présentation-en-français)

## Overview

| Property | Value |
|---|---|
| Application name | OneX |
| Android application ID | `com.onex.app` |
| Main language | Java |
| UI | Android XML layouts and Material Components |
| Minimum Android version | Android 7.0 (API 24) |
| Compile SDK | 36 |
| Target SDK | 34 |
| Java compatibility | Java 17 |
| Android Gradle Plugin | 8.13.0 |
| Gradle wrapper | 9.0.0 |

## Main capabilities

- **Account access:** sign-in, account registration, account recovery, and authenticated session handling.
- **Registration and identity information:** country selection, identity-document details and image selection, BNB Smart Chain public wallet address entry, and an explicit review of submitted details and legal consent.
- **Account and device management:** account information, registered-device status, account security actions, and account deletion requests subject to OneX eligibility and safety checks.
- **Financial account interface:** account balances and authenticated financial actions, including BSC-USD deposits, XTU returns for XTU-Free qualification, P2P transfers, XTU withdrawals, OneX disbursements and Seller Market participation.
- **Transaction history:** account-scoped local caching, transaction details, filtering and search, with older records loaded in pages. History synchronization is designed to request at most 50 records per page.
- **In-app notifications:** unread badge, notification preview, full notification inbox, read status, and account-scoped local caching.
- **QR code tools:** display of the account QR code and scanning of OneX recipient QR codes using the camera or an image selected from the device.
- **Legal information and help:** access to the Terms & Conditions, Privacy Policy and an offline English/French FAQ, including a direct FAQ link from financial action forms.
- **Language support:** English and French resources.
- **Deposit modes:** BSC-USD credits XTU assets; eligible returns of previously withdrawn XTU may qualify the separate XTU-Free balance. XTU-Free is reserved for eligible OneX disbursement requests and cannot be used to purchase XTU assets.

OneX remains authoritative for account status, balances, eligibility, transaction outcomes, seller-market availability, and notification state. Local data is used to support the user interface and offline access to previously synchronized records; it does not replace validation performed by OneX.

## Technology stack

- Java 17
- Android SDK / Android Gradle Plugin
- AndroidX Core, AppCompat, ConstraintLayout, Lifecycle, Navigation, DrawerLayout, SplashScreen and RecyclerView
- Material Components for Android
- Room for local transaction-history and notification data
- CameraX for camera-based QR scanning
- ML Kit Barcode Scanning and ZXing Core for barcode/QR workflows
- Gradle Kotlin DSL for build configuration

## Requirements

Install the following tools before building:

1. Android Studio with support for Android Gradle Plugin `8.13.0`.
2. JDK 17.
3. Android SDK Platform 36.
4. Android SDK Build-Tools compatible with the installed Android Gradle Plugin.

The Gradle wrapper downloads the configured Gradle distribution when it is not already cached. The first build therefore requires network access to the configured Gradle and Maven repositories.

## Getting started

Clone the repository and open the project root (the directory containing `settings.gradle.kts`) in Android Studio:

```bash
git clone https://github.com/EddyRafidison/OneX.git
cd OneX
```

Allow Android Studio to complete the Gradle sync and install any missing Android SDK components it requests.

## Build commands

On Linux or macOS:

```bash
./gradlew :app:assembleDebug
```

On Windows:

```bat
gradlew.bat :app:assembleDebug
```

The debug APK is normally written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

To run the Java compilation check configured to reject deprecated API warnings:

```bash
./gradlew :app:checkDeprecatedApiUsage
```

To run Android lint checks:

```bash
./gradlew :app:lint
```

The build configuration treats Java deprecation warnings as errors (`-Werror`) and configures Android lint to abort on errors. Review the output of the actual build environment before distributing an APK.

## Project structure

```text
.
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/                 # Country catalogue and offline bilingual FAQ
│       ├── java/com/onex/app/      # Activities, fragments, ViewModels and data layer
│       ├── java/com/onex/security/ # Device authorization support
│       └── res/                    # Layouts, drawables, themes and localized strings
├── docs/                           # Android implementation notes
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```

## API configuration

The current application build configuration defines the OneX API base URL in `app/build.gradle.kts` through the `ONEX_API_BASE_URL` BuildConfig field:

```kotlin
buildConfigField(
    "String",
    "ONEX_API_BASE_URL",
    "\"https://onex-app.com\""
)
```

For a separate development or staging environment, update this value through the project's build configuration before building that variant. The Android client expects an HTTPS API origin. Do not add API secrets, database credentials, private keys, signing secrets, or other OneX-internal credentials to the mobile application.

The build generates a timestamp-based version name in UTC using `yyyyMMddHHmm`. The numeric Android `versionCode` is generated from seconds elapsed since `2020-01-01T00:00:00Z`, with a check against Android's supported maximum.

## Permissions and security

The manifest currently declares:

- `INTERNET` — communication with the OneX API.
- `ACCESS_NETWORK_STATE` — network-connectivity checks.
- `CAMERA` — live QR-code scanning. Camera hardware is declared optional, and the app also supports selecting a QR image from device storage.

Cleartext network traffic is disabled in the application manifest (`android:usesCleartextTraffic="false"`). Account authorization and financial decisions must be validated by the OneX system. Never commit real user documents, account recovery phrases, wallet private keys, production credentials, or release keystores to the repository.

## Notifications and synchronization

OneX uses an authenticated **in-app notification inbox** with local Room-backed caching. The application synchronizes notification state when it can contact OneX. Previously synchronized notifications can remain visible locally while offline, but new OneX platform events cannot be fetched without connectivity.

The current Android project does not implement Firebase Cloud Messaging or Telegram delivery. The in-app inbox is not an instant push channel and does not promise immediate notification while the application is closed or the device is offline.

## Localization

English resources are stored in `app/src/main/res/values/`; French translations are stored in `app/src/main/res/values-fr/`. When adding or changing user-facing text, keep both resource sets aligned, including formatted string parameters and plurals where applicable.

## Build and verification notes

The repository includes implementation notes under `docs/`. These documents describe selected application behaviors and integration contracts; they are not substitutes for running the application against a configured backend.

Before a release:

- Build the intended variant with the checked-in Gradle wrapper.
- Run the Java deprecation check and Android lint.
- Test sign-in, registration, recovery, account/device actions, transaction history, notifications, QR scanning and financial workflows against the matching OneX platform version.
- Verify seller-market admission, global suspension messaging and the remaining-time dialog against OneX platform responses.
- Confirm that release signing and distribution settings are supplied securely by the release environment.

A successful source inspection or XML parse alone does not establish that an APK has been built or fully tested on a device. Record the results of actual build and device tests for each release.

## License

No `LICENSE` file is included in this Android project archive. Add the license selected by the project owner before granting redistribution or reuse rights.

---

## Présentation en français

OneX est l’application Android cliente de la plateforme OneX. Elle fournit une interface mobile pour l’accès sécurisé au compte, l’inscription, la récupération du compte, la gestion des informations et des appareils, les fonctionnalités financières proposées par le système OneX, l’historique des transactions et la boîte de réception des notifications intégrées.

L’application est développée en **Java**, avec des interfaces Android XML et les composants Material. Elle propose des ressources en français et en anglais. La recharge BSC-USD crédite des actifs XTU ; le retour de XTU précédemment retirés peut qualifier un solde interne XTU-Free, réservé aux demandes de décaissement OneX et non à l’achat d’actifs XTU.

### Fonctionnalités principales

- Connexion, inscription et récupération du compte.
- Saisie des informations d’identité, sélection du pays, ajout des images des documents et récapitulatif avant confirmation.
- Consultation du compte, état de l’appareil autorisé et actions de sécurité.
- Consultation des soldes et accès aux opérations financières autorisées par OneX.
- Accès au Marché des vendeurs, avec vérification de l’éligibilité et de la disponibilité globale par OneX.
- Historique des transactions avec cache local, recherche, filtres, détails et chargement paginé (jusqu’à 50 enregistrements par page).
- Notifications intégrées, badge des éléments non lus, consultation complète et cache local.
- Affichage et lecture de QR codes OneX par caméra ou depuis une image.
- Accès aux Conditions générales, à la Politique de confidentialité et à la FAQ hors ligne, également accessible depuis les formulaires d’opérations financières.

### Environnement de développement

- JDK 17 et Android Studio compatible avec Android Gradle Plugin 8.13.0.
- Android SDK Platform 36.
- Gradle Wrapper 9.0.0.
- `minSdk 24` (Android 7.0), `targetSdk 34`.

Compiler l’application en mode debug :

```bash
./gradlew :app:assembleDebug
```

Vérifier la compilation Java et les avertissements d’API dépréciées :

```bash
./gradlew :app:checkDeprecatedApiUsage
```

Le système OneX reste la référence pour les soldes, les droits d’accès, l’éligibilité, les résultats financiers, l’état du Marché des vendeurs et les notifications. Les notifications sont synchronisées dans l’application lorsque la connexion à OneX est disponible ; elles ne constituent pas un service push instantané.

Pour les détails techniques, consultez le dossier `docs/` et les fichiers de configuration Gradle du projet.
