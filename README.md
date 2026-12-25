# OneX — Android application

**OneX** is the Android client for the OneX platform. It provides a secure mobile interface for account access, profile and device management, financial account features, transaction history, and the authenticated in-app notification inbox.

The application is built with **Java and Android XML layouts**. Its interface is available in English and French.

## Contents

- [Overview](#overview)
- [Screenshots](#screenshots)
- [Main capabilities](#main-capabilities)
- [Technology stack](#technology-stack)
- [Requirements](#requirements)
- [Getting started](#getting-started)
- [Build commands](#build-commands)
- [Project structure](#project-structure)
- [API configuration](#api-configuration)
- [Permissions and security](#permissions-and-security)
- [Notifications and synchronization](#notifications-and-synchronization)
- [Financial fee disclosure](#financial-fee-disclosure)
- [Message feedback and diagnostics](#message-feedback-and-diagnostics)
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
| Screen orientation | Portrait for every declared Activity |
| Compile SDK | 37 |
| Target SDK | 34 |
| Java compatibility | Java 17 |
| Android Gradle Plugin | 9.1.1 |
| Gradle wrapper | 9.3.1 |


## Screenshots

The following original PNG captures illustrate the OneX Android interface in **Debug Preview**. They are kept at their original resolution and are embedded directly from `docs/screenshots/`.

All account details, balances, QR identity, notification counts and transaction information shown in these screenshots are fictitious preview data. They do not represent a real account and do not create financial records. In the Home capture, the balances are visible because the eye control has been tapped; both balances remain masked by default when Home is first opened.

<p align="center">
  <strong>Home screen / Accueil</strong><br />
  <a href="docs/screenshots/home_open.png">
    <img src="docs/screenshots/home_open.png" alt="OneX Home screen showing the Profit table, financial actions, notification badge and recent transactions" width="360" />
  </a>
</p>

<p align="center">
  <strong>Account drawer / Menu latéral du compte</strong><br />
  <a href="docs/screenshots/drawer_open.png">
    <img src="docs/screenshots/drawer_open.png" alt="OneX account drawer showing the sample QR code and fictitious personal and account information" width="360" />
  </a>
</p>

The images can be opened at full resolution by selecting either screenshot. Their source PNG files are preserved unchanged in the repository.

## Main capabilities

- **Account access:** sign-in, account registration, account recovery, and authenticated session handling.
- **Registration and identity information:** country selection, identity-document details and image selection, BNB Smart Chain public wallet address entry, and an explicit review of submitted details and legal consent.
- **Account and device management:** account information, registered-device status, account security actions, and account deletion requests subject to OneX eligibility and safety checks.
- **Financial account interface:** account balances and authenticated financial actions, including BSC-USD deposits, XTU returns for XTU-Free qualification, XTU withdrawals and Seller Market participation. HomeActivity presents P2P transfer and XTU-Free disbursement as separate choices; each opens a dedicated form, with `ONEX` locked as the disbursement recipient. A red dot marks a newly confirmed XTU-Free deposit until the user reveals the available balance in the transfer choices. The compact four-column Home table displays `Profit` (ON/OFF), `Start price` (the saved cycle `base_price` while Profit is ON, otherwise the user's current individual `unit_price`), `Current price` (always the system's current `global_unit_price`), and `Target price` (the individual cycle target). The Start price header also shows the small `XTU/Root` ratio-format hint.
- **Profit and Seller status indicators:** both indicators display `?` in a neutral color until a reliable state is received from OneX. Profit is `OFF` for a zero main principal, a `paused`/`capped` cycle, or a confirmed active Seller campaign; Seller has its own ON/OFF/? badge. Seller admission requires Profit to be OFF and the recorded individual remuneration rate to be at least 9%. A campaign can never coexist with Profit `watching`; the server stops and freezes any legacy/inconsistent watching cycle it detects. Unknown or failed responses never become OFF by default unless an active Seller campaign itself is explicitly confirmed.
- **Zero main XTU balance guidance:** after a valid account balance is received, HomeActivity shows one bilingual, cancelable prompt per session when the ordinary XTU balance is exactly zero. XTU-Free is excluded. The purchase action opens the BSC-USD deposit page; the receive action opens the account drawer with the user’s OneX username and QR code; Ignore dismisses the prompt. The prompt is queued behind legal updates, administrative announcements, open dialogs, the notification popup and the account drawer to avoid overlapping windows.
- **Transaction history:** account-scoped local caching, transaction details, filtering and search, with older records loaded in pages. Home renders up to three available recent rows in a vertical container inside its parent NestedScrollView. The full History screen uses one measured content frame: production uses a paged RecyclerView, while Debug Preview renders all in-memory sample rows in a dedicated vertical ScrollView to avoid RecyclerView/parent measurement issues. History synchronization is designed to request at most 50 records per page. P2P compact history rows show the transaction-time recipient fee multiplier (for example, `Recipient fees: ×0.03`) instead of a calculated XTU fee amount; the transaction detail dialog continues to show the actual fee amounts in XTU and initial assets. The server provides `recipient_fee_rate_percent`, reconstructed from the net recipient credit and fee amounts persisted for that transaction, not from the current global rate. Because OneX applies whole-number percentage rates, the reconstructed historical percentage is rounded HALF_UP to the nearest integer; Android also rounds the resulting decimal multiplier HALF_UP to two fractional digits (3% => ×0.03, 4% => ×0.04). Older locally cached records without the field reconstruct the percentage from their stored initial-asset amounts. Transaction IDs are preserved as exactly 20-digit decimal strings with leading zeroes, matching the server's positive MySQL `BIGINT UNSIGNED` range (maximum numeric value `18446744073709551615`); they are never converted to floating-point or signed 64-bit numbers. `TransactionHistoryIdPolicy` is the shared validator and fixed-width sort-key generator used by the API parser and Debug Preview. The server serializes every history query ID with SQL `CAST(id AS CHAR)` so JavaScript cannot round a large integer before JSON serialization. The empty-history incremental cursor sentinel is twenty zeroes and is accepted only as a cursor; it is never accepted or displayed as a transaction ID.
- **In-app notifications:** unread badge, a Home popup with the four latest notifications and a conditional **See all** entry when more than four exist, full notification inbox, read status, and account-scoped local caching. Notification titles and bodies are shown in full with dynamic row height in both surfaces; tapping a notification only marks it as read and never navigates. Legacy navigation prompts and route/action payloads are stripped.
- **Debug dashboard preview:** Debug Preview holds fictitious XTU/Root balances in memory but keeps both balances masked when Home opens until the user taps the eye control; it also displays Seller OFF, Profit ON with sample prices, a red Transfer dot, five server-contract notification samples (three unread: Seller campaign activation, Seller sale with final BSC-USD payout confirmation, and Seller campaign cancellation; two read: incoming XTU transfer and a real individual-remuneration target transition), five sample history transactions, and a drawer QR code for `EDDY-123456`. Home shows the three latest transactions; **See all** appears only when the total exceeds three. The notification popup shows the four latest items and **See all** appears only when the total exceeds four. Full history and notification screens reuse the same in-memory samples. History searches open the dedicated History screen. All preview values remain in memory only and never create account, notification, deposit, or financial records.
- **Administrative announcements:** a non-cancelable bilingual HTML announcement dialog returned by `/app/signin` and `/app/user-last-stock` only while the publication is active, unexpired and unread. The dialog shows the publication date using the same localized device-timezone formatter as transaction history; the validity deadline is not shown. The app checks `expires_at_ms` against the server timestamp/elapsed time before display and acknowledgement. `Later` dismisses only for the current app session and causes the notice to appear again after the next sign-in. `Okay` sends a signed read receipt, accepted only while the announcement remains active and valid. Announcement content is kept in memory only and is not written to the Android database.
- **QR code tools:** display of the account QR code and scanning of OneX recipient QR codes using the camera or an image selected from the device.
- **Legal information and help:** access to the Terms & Conditions, Privacy Policy and an offline English/French FAQ, including a direct FAQ link from financial action forms.
  The FAQ explains Profit ON/OFF using the system’s current XTU price, first and subsequent cycles, the individual remuneration formula and current 9% maximum at `tfees = 3%`, the 300 XTU valuation cap, Priority Seller eligibility, seller-reserve restrictions and the conditional immediate cancellation of a Seller campaign after 30 full minutes when its committed reserve remains completely untouched, the password requirement, and the need for a new Profit cycle reaching at least 9% after a successful cancellation, the separation of XTU-Free, and automatic or administrative account deactivation. The Contact OneX form recommends English or French and suggests using a translation tool when needed.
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

1. Android Studio with support for Android Gradle Plugin `9.1.1`.
2. JDK 17.
3. Android SDK Platform 37.
4. Android SDK Build-Tools compatible with the installed Android Gradle Plugin.

The Gradle wrapper downloads the configured Gradle distribution when it is not already cached. The first build therefore requires network access to the configured Gradle and Maven repositories.

## Getting started

Clone the repository and open the project root (the directory containing `settings.gradle.kts`) in Android Studio:

```bash
git clone https://github.com/EddyRafidison/OneX.git
cd OneX
```

Allow Android Studio to complete the Gradle sync and install any missing Android SDK components it requests.

## Seller lifecycle notification contract and Debug Preview parity

The Debug Preview inbox contains only notification types produced by the current OneX server. Its sample set is: `seller_campaign_activated` (new active campaign), `seller_payout_confirmed` (successful Seller sale and final BSC-USD settlement), `seller_campaign_cancelled_by_user` (user cancellation), `incoming_xtu_transfer` (recipient only), and `individual_remuneration_target_reached` (confirmed Profit target stop). A completed Seller sale has one success notification, emitted only after canonical BSC-USD payout confirmation; there is no separate `seller_sale_successful` notice or payout-queued notice. The payout event key follows the server format `seller-payout:<payout-id>:confirmed`; the preview uses `seller-payout:910005:confirmed`. Categories use the server allow-list (`seller`, `transaction`, and `remuneration`), notification IDs are numeric strings, and payloads retain only safe business metadata (`reference`, `campaign_id`) after the server sanitizer; no screen route or tap action is included.

The server also notifies a Seller after support-driven campaign closure and global expiry/suspension closure; those two closure-specific samples are not included in this five-item preview. Preview data never invents a notification for an outgoing ordinary P2P transfer or standard disbursement. The production inbox remains server-authoritative; preview notifications are immutable in-memory samples and are never inserted into Room or sent to the API.

The current app archive uses Android Gradle Plugin `9.1.1`, Gradle Wrapper `9.3.1`, `compileSdk 37`, `targetSdk 34`, and Java 17. Preserve the project's `-Werror` compiler policy.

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
├── docs/                           # Android implementation notes and screenshots
│   └── screenshots/                # Original Debug Preview PNG captures
│       ├── home_open.png
│       └── drawer_open.png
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

The current Android project does not implement Firebase Cloud Messaging or Telegram delivery. The in-app inbox is not an instant push channel and does not promise immediate notification while the application is closed or the device is offline. Administrative announcements are a separate server-controlled modal: their sanitized HTML is rendered with Android's HTML text parser, and read confirmation is recorded only after a successful signed server response.

## Message feedback and diagnostics

OneX separates positive server confirmations from errors and ordinary interface feedback:

- A **top Snackbar** is reserved for positive confirmations returned by OneX.
- Local validation, copy confirmations, permission guidance and other ordinary messages use the **bottom Snackbar**. Network unavailability is also reported at the bottom on ordinary screens.
- Network unavailability is reported with the same complete message on ordinary screens: **“Internet unavailable. Click to open Settings”**. The entire bottom Snackbar surface is clickable and opens Android network settings. On Home, the same wording appears in a red TextView occupying the status strip in place of the horizontal progress indicator; the full TextView is clickable, and it is hidden by default and restored when validated Internet access returns. Bottom-sheet Fragments use a Snackbar anchored inside the modal window, so the whole notice remains visible and clickable instead of appearing behind the sheet.
- Failed OneX requests and unexpected Java exceptions are stored in a local diagnostics history, not displayed as Snackbars. API responses are logged centrally once; higher-level screens add a fallback entry only when the response has no recognized failure reason, avoiding duplicate records. A compact red diagnostic banner appears at the bottom of normal screens and inside active registration/recovery sheets for three seconds after a new incident. It contains only the latest reason (up to three lines), a warning icon and a centered **View all** action. The banner slides in from the left and exits to the right; each new incident updates the displayed reason and restarts the three-second timer. Its fixed overlay consumes touches in the banner area until the exit animation finishes, preventing taps from reaching views behind it. **View all** opens the complete **Failures and bugs** history.
- Each diagnostics entry includes its category, date/time and reason. Java exception details include a bounded stack trace. When a Java exception is copied, the clipboard text additionally includes the device manufacturer/model and Android release/API level. These details are generated only at copy time; they are not shown in the incident list, stored in the diagnostic record or automatically sent to OneX. The **Copy** button has an explicit theme-aware Ripple feedback. The RecyclerView refreshes immediately if a new incident is recorded while the diagnostics screen is open.
- Uncaught Java exceptions are committed to local storage before the normal crash handler is called. Since the process terminates, the saved crash entry is presented in the diagnostic banner when the login screen opens after the next restart. Diagnostics raised while SplashActivity is visible are also held until the login screen; SplashActivity never displays the banner. Caught unexpected exceptions can be recorded immediately.
- The diagnostics log is local to the device and is strictly limited to the **100 most recent incidents**. When a new incident makes the total exceed 100, the oldest entry is automatically removed. Any oversized log left by an earlier app version is pruned on application startup. OneX does not upload these logs automatically. The user can copy an entry and share it through their chosen support channel.

Existing Dialog and AlertDialog flows are preserved. Routine field validation and expected permission/network state handling are not treated as unexpected Java bugs.

## Localization

English resources are stored in `app/src/main/res/values/`; French translations are stored in `app/src/main/res/values-fr/`. When adding or changing user-facing text, keep both resource sets aligned, including formatted string parameters and plurals where applicable.

## Latest build correction

The fee-disclosure rendering in `BalanceActionFragment` uses separate `TextView.setText` calls for resource IDs and generated `CharSequence` content. This avoids a mixed-type conditional expression that cannot be resolved by Java overload selection. The `java.util.regex.Pattern` import required by the amount and identifier validators is present.

## Build and verification notes

The repository includes implementation notes under `docs/`. These documents describe selected application behaviors and integration contracts; they are not substitutes for running the application against a configured backend.

Build note for this supplied source snapshot: it contains the `app/` module and Gradle wrapper support files, but the uploaded archive did not include the root-level `gradlew`, `gradlew.bat`, `settings.gradle(.kts)` or root `build.gradle(.kts)` files. Restore these from the complete AndroidIDE/Android Studio project before invoking Gradle. The wrapper properties specify Gradle 9.3.1.

Before a release:

- Build the intended variant from the complete project root with the Gradle wrapper.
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

L’application est développée en **Java**, avec des interfaces Android XML et les composants Material. Elle propose des ressources en français et en anglais. Toutes les activités sont verrouillées en orientation portrait dans le manifeste. La recharge BSC-USD crédite des actifs XTU ; le retour de XTU précédemment retirés peut qualifier un solde interne XTU-Free, réservé aux demandes de décaissement OneX et non à l’achat d’actifs XTU.


### Captures d’écran

Les captures **Home / Accueil** (`docs/screenshots/home_open.png`) et **Drawer / Menu latéral** (`docs/screenshots/drawer_open.png`) présentent l’interface en DEBUG PREVIEW. Les PNG originaux sont conservés sans modification. Toutes les informations personnelles, le QR code, les soldes, les notifications et les transactions représentés sont fictifs. Sur la capture Home, les soldes ont été révélés manuellement ; ils restent masqués par défaut à la première ouverture de Home.

### Fonctionnalités principales

- Connexion, inscription et récupération du compte.
- Saisie des informations d’identité, sélection du pays, ajout des images des documents et récapitulatif avant confirmation.
- Consultation du compte, état de l’appareil autorisé et actions de sécurité.
- Consultation des soldes et accès aux opérations financières autorisées par OneX.
- Accès au Marché des vendeurs, avec vérification de l’éligibilité et de la disponibilité globale par OneX.
- Historique des transactions avec cache local, recherche, filtres, détails et chargement paginé (jusqu’à 50 enregistrements par page). Les identifiants historiques sont des chaînes décimales positives exactement 20 chiffres avec zéros à gauche, correspondant au `BIGINT UNSIGNED` du serveur (maximum numérique `18446744073709551615`) ; Android les valide sans conversion numérique approximative. Le curseur initial d’un historique vide est représenté par vingt zéros et n’est jamais affiché comme identifiant de transaction.
- Notifications intégrées, badge des éléments non lus, consultation complète et cache local. Le popup et la page complète affichent le contenu entier sans ellipse ; toucher une notification la marque uniquement comme lue, sans navigation vers une autre page.
- Annonces administratives bilingues affichées dans un dialogue HTML non annulable uniquement si elles sont actives, valides et non lues. La date de publication est affichée en heure locale ; l'échéance reste invisible. Android vérifie les métadonnées d'expiration avant l'affichage et l'acquittement. « Plus tard » reporte l'annonce à la prochaine connexion sans confirmer sa lecture ; « D'accord » transmet un accusé de lecture signé au serveur. Le contenu n'est pas enregistré dans la base locale Android.
- Tableau `Profit` sur HomeActivity avec quatre colonnes de largeur égale : `Profit` (ON/OFF), `Start price` (base_price enregistré au lancement du cycle lorsque Profit est ON, sinon unit_price individuel courant lorsque Profit est OFF), `Current price` (prix actuel du système en XTU) et `Target price` (prix cible du cycle). Le serveur fournit ces valeurs séparément ; le prix cible reste affiché après son atteinte, même si le prix du système continue d'augmenter.
- Affichage et lecture de QR codes OneX par caméra ou depuis une image.
- Accès aux Conditions générales, à la Politique de confidentialité et à la FAQ hors ligne, également accessible depuis les formulaires d’opérations financières.


### Déclaration des frais financiers

Il n’existe pas de route autonome `/app/tfees` dans cette version du système OneX. Le taux général `tfees` est fourni dans le champ `fees` de la route authentifiée `POST /app/user-last-stock`. Avant toute opération financière, l’application Android récupère ce barème depuis cette photographie du compte et utilise également les champs `fees`, `xtu_deposit_fee_percent`, `xtu_blockchain_transfer_fee_percent`, `xtu_deposit_gas_fee_deducted` et `xtu_global_disbursement_active` de la photographie du compte. Aucun pourcentage n’est codé en dur. Le champ `fees` représente le taux général `tfees`. Le champ `xtu_deposit_fee_percent` est déjà calculé par OneX selon l’état actuel de la campagne ; Android ne doit pas le recalculer. Les taux sont brièvement mis en cache pour l’affichage, actualisés lorsqu’ils deviennent anciens et inclus dans la boîte de confirmation finale. Si le barème en direct ne peut pas être vérifié, l’opération financière est bloquée plutôt que poursuivie sans déclaration des frais.

L’écran d’action explique, pour chaque mode, le porteur des frais et leur application :

- **Recharge BSC-USD :** le taux `fees` en vigueur est déduit du montant brut avant le calcul du crédit net du compte.
- **Retour XTU :** le taux `xtu_deposit_fee_percent` fourni par OneX s’applique aux retours admissibles ; les frais de transfert du contrat XTU proviennent de la photographie du compte ; le gas BNB de consolidation est déduit séparément en équivalent XTU lorsque le serveur l’indique.
- **Transfert P2P :** le destinataire supporte le taux `fees`/`tfees`, déduit avant le crédit net en actifs initiaux. Le débit brut XTU demandé à l’expéditeur reste inchangé.
- **Décaissement OneX :** aucun `tfees` ordinaire n’est appliqué ; le gas BNB est déduit séparément du paiement en BSC-USD, et non du montant XTU-Free demandé.
- **Campagne vendeur :** aucun `tfees` ordinaire n’est appliqué à l’activation ni aux paiements vendeurs ; le gas BNB est déduit séparément du paiement.
- **Retrait personnel XTU :** aucun `tfees` ordinaire n’est appliqué ; les frais de transfert du contrat proviennent de la photographie du compte et le gas BNB estimé est converti en XTU puis déduit du montant brut demandé.

L’application lit ces taux dans `/app/user-last-stock`, et non dans un champ d’affichage de la réponse d’instructions `/app/deposit`. Le serveur expose actuellement une ancienne valeur `blockchain_transfer_fee_percent` dans la configuration des instructions de dépôt, différente de `xtu_blockchain_transfer_fee_percent` dans la photographie du compte. Android utilise volontairement le champ de la photographie du compte, cohérent avec le contrat XTU actuel et les Conditions générales (0 % de frais de transfert contractuel). La réponse serveur devra être harmonisée dans une prochaine mise à jour backend pour supprimer cette incohérence historique.

Les coûts de gas BNB varient. L’application explique où ils sont déduits, mais l’API actuelle de retrait/décaissement ne fournit pas de route de cotation en lecture seule permettant de calculer leur montant exact avant l’envoi de la demande. Le montant exact estimé est donc affiché par OneX lorsque la réponse de l’opération le fournit ; l’application n’invente aucun montant de gas avant la demande.

### Messages et diagnostics

OneX distingue les confirmations positives du système, les messages ordinaires et les incidents :

- Le **Snackbar supérieur** est réservé aux confirmations positives renvoyées par OneX.
- Les validations locales, confirmations de copie, consignes d’autorisation et autres messages habituels utilisent le **Snackbar inférieur**. L’indisponibilité d’Internet y est également signalée sur les écrans ordinaires.
- Sur Home, l’absence d’Internet est signalée par un court bandeau rouge dans la zone de statut, à la place de la barre de progression horizontale. Il est masqué par défaut, disparaît lorsque la connexion Internet est de nouveau validée et affiche le texte complet « Connexion Internet indisponible. Appuyez pour ouvrir les paramètres » ; toute la surface du TextView est cliquable et ouvre les réglages réseau Android. Dans les BottomSheets d’inscription et de récupération, le Snackbar est ancré dans la fenêtre modale afin de rester visible au-dessus de l’écran parent ; toute sa surface ouvre les paramètres réseau.
- Les requêtes OneX échouées et les exceptions Java inattendues sont enregistrées dans un historique local de diagnostics, sans Snackbar. Les réponses API sont journalisées une seule fois dans la couche centrale ; les écrans n’ajoutent une entrée de secours que si aucun motif d’échec reconnu n’est disponible, afin d’éviter les doublons. Un bandeau rouge compact apparaît en bas des écrans normaux et à l’intérieur des feuilles d’inscription/récupération pendant trois secondes après un nouvel incident. Il affiche uniquement le dernier motif (trois lignes maximum), une icône d’alerte et l’action centrée **Tout voir**. Il entre depuis la gauche et sort vers la droite ; chaque nouvel incident actualise le motif et relance le délai de trois secondes. La couche overlay fixe intercepte les clics dans sa zone jusqu’à la fin de l’animation de sortie afin qu’aucun élément situé derrière ne reçoive ces clics. **Tout voir** ouvre l’historique complet **Échecs et erreurs**.
- Chaque entrée indique sa catégorie, sa date et son motif. Lorsqu’une exception Java est copiée, le texte du presse-papiers ajoute le fabricant/modèle de l’appareil ainsi que la version d’Android et son niveau d’API. Ces informations sont générées uniquement au moment de la copie : elles ne sont pas affichées dans la liste des incidents, enregistrées dans la fiche de diagnostic ni transmises automatiquement à OneX. Les exceptions Java incluent une trace technique limitée. Le bouton **Copier** place les informations de diagnostic dans le presse-papiers et fournit un retour tactile Ripple adapté au thème. La liste RecyclerView se met à jour immédiatement lorsqu’un nouvel incident est enregistré pendant que cette page est ouverte.
- Les exceptions Java non interceptées sont enregistrées de façon synchrone avant l’appel au gestionnaire normal de crash. Comme le processus s’arrête, l’entrée du crash est présentée dans le bandeau lorsque la page de connexion s’ouvre après le redémarrage. Les incidents provenant du Splashscreen sont également reportés jusqu’à la page de connexion ; le Splashscreen n’affiche jamais le bandeau. Les exceptions inattendues interceptées peuvent être enregistrées immédiatement.
- L’historique est conservé localement sur l’appareil et limité strictement aux **100 incidents les plus récents**. Lorsqu’un nouvel incident fait dépasser cette limite, le plus ancien est automatiquement supprimé. Tout historique dépassant la limite après une ancienne version est automatiquement nettoyé au démarrage de l’application. OneX ne téléverse pas ces diagnostics. L’utilisateur peut copier une entrée et la partager par le canal d’assistance de son choix.

Les parcours Dialog et AlertDialog existants sont conservés. Les validations habituelles des champs et les états attendus des autorisations ou du réseau ne sont pas considérés comme des bugs Java inattendus.

### Environnement de développement

- JDK 17 et Android Studio compatible avec Android Gradle Plugin 9.1.1.
- Android SDK Platform 37.
- Gradle Wrapper 9.3.1.
- `minSdk 24` (Android 7.0), `targetSdk 34`.

L’archive source reçue pour cette mise à jour contient le module `app/` et les fichiers de support du wrapper, mais pas les fichiers racine `gradlew`, `gradlew.bat`, `settings.gradle(.kts)` et `build.gradle(.kts)`. Il faut les restaurer depuis le projet AndroidIDE/Android Studio complet avant de lancer Gradle. La configuration du wrapper indique Gradle 9.3.1.

Compiler l’application en mode debug depuis la racine du projet complet :

```bash
./gradlew :app:assembleDebug
```

Vérifier la compilation Java et les avertissements d’API dépréciées :

```bash
./gradlew :app:checkDeprecatedApiUsage
```

Le système OneX reste la référence pour les soldes, les droits d’accès, l’éligibilité, les résultats financiers, l’état du Marché des vendeurs et les notifications. Les notifications sont synchronisées dans l’application lorsque la connexion à OneX est disponible ; elles ne constituent pas un service push instantané.

Pour les détails techniques, consultez le dossier `docs/` et les fichiers de configuration Gradle du projet.

### Aperçu développeur et diagnostic en Debug

Dans les builds **Debug**, l’aperçu sans authentification s’ouvre par un appui long sur le bouton normal **Se connecter**. Un appui simple conserve le parcours habituel d’authentification. Le gestionnaire d’appui long n’est pas installé dans les builds **Release**, et `DebugPreview.isEnabled()` vérifie également `BuildConfig.DEBUG`.

Les bandeaux persistants « MODE PREVIEW » ont été retirés de Home et des écrans d’action afin de permettre les captures d’écran. Le mode aperçu reste toutefois distinct d’une session authentifiée : les soldes réels ne sont pas affichés et les opérations OneX restent bloquées. Le bouton de test d’exception Java a été supprimé ; l’enregistrement normal des incidents réels et le bandeau de diagnostic restent actifs. Le bandeau de diagnostic utilise uniquement ses animations horizontales d’entrée et de sortie, sans clignotement.

## Debug Preview and diagnostics

In **Debug** builds, the unauthenticated UI preview is opened by long-pressing the normal **Sign in** button. A regular tap continues through the normal authentication flow. The long-click listener is not installed in **Release** builds, and `DebugPreview.isEnabled()` independently checks `BuildConfig.DEBUG`.

The persistent “DEBUG PREVIEW” banners have been removed from Home and action screens to keep screenshots clean. Preview mode remains separate from a real authenticated session: live balances are not shown and OneX operations remain blocked. The Java exception test button has been removed; normal logging of real incidents and the bottom diagnostic banner remain active. The diagnostic banner uses horizontal enter/exit motion only and does not flash.

The four financial action screens and account-action screens continue to monitor network availability throughout their visible lifecycle. The offline Snackbar remains clickable over its full surface and displays a theme-aware Ripple. Home history search continues to show a no-results search message only when a username term or directional filter is actually selected.



### Financial fee disclosure

This OneX version does not expose a separate `/app/tfees` endpoint. The general `tfees` rate is returned as the `fees` field by the authenticated `POST /app/user-last-stock` route. Before a financial action can proceed, the Android app loads the fee schedule from this account snapshot and also uses the response fields `fees`, `xtu_deposit_fee_percent`, `xtu_blockchain_transfer_fee_percent`, `xtu_deposit_gas_fee_deducted` and `xtu_global_disbursement_active`; it does not hard-code fee percentages. The `fees` field is the current general `tfees` rate. `xtu_deposit_fee_percent` is already calculated by OneX for the current campaign state and must not be recalculated by Android. Fee information is cached briefly for display, refreshed when stale, included in the final confirmation dialog and refreshed again when necessary. If the live fee schedule cannot be verified, the financial request is blocked rather than proceeding without disclosure.

The action screen explains the fee bearer and application for each mode:

- **BSC-USD deposit:** the current `fees` rate is deducted from the gross deposit before the net account credit is calculated.
- **XTU return:** the server-provided `xtu_deposit_fee_percent` applies to eligible returns; the XTU contract transfer fee comes from the snapshot; BNB consolidation gas is deducted separately in its XTU equivalent when the server indicates it is applicable.
- **P2P transfer:** the recipient bears `fees`/`tfees`, deducted before the recipient's net initial-asset credit. The sender's requested gross XTU debit remains unchanged.
- **OneX disbursement:** ordinary `tfees` are not charged; BNB network gas is deducted separately from the BSC-USD payout, not from the requested XTU-Free amount.
- **Seller campaign:** no ordinary `tfees` are charged for campaign activation or seller payouts; BNB gas is deducted separately from the payout.
- **Personal XTU withdrawal:** no ordinary `tfees` are charged; the contract transfer fee is disclosed from the account snapshot and estimated BNB gas is converted to XTU and deducted from the gross request.

The app reads these rates from `/app/user-last-stock`, not from a display-only field in the `/app/deposit` instructions response. The server currently exposes a legacy `blockchain_transfer_fee_percent` value in the deposit-instructions config which differs from `xtu_blockchain_transfer_fee_percent` in the account snapshot. Android intentionally uses the account snapshot field, which agrees with the current token contract and Terms (0% contract transfer fee). The server response should be harmonized in a subsequent backend update to remove this legacy discrepancy.

BNB gas costs are variable. The Android screen explains where gas is deducted, but the current withdrawal/disbursement API does not expose a separate read-only gas-quote endpoint before submission. Accordingly, exact gas is shown by OneX when its operation response supplies the estimate; the app does not invent a pre-submit gas amount.

## Correctifs de compilation et du dialogue de transfert (20 décembre 2026)

La dernière correction de `HomeActivity.java` :

- ajoute l'import explicite de `com.onex.security.OneXDeviceAuth` ;
- remplace la référence à l'attribut Material `colorError` non disponible par une teinte rouge explicite pour le point d'alerte ;
- supprime la deuxième déclaration de `dp(float)` ;
- utilise `MaterialAlertDialogBuilder.setView(View)` sans l'ancienne surcharge dépréciée avec marges.

Le dialogue P2P / Disbursement utilise maintenant un en-tête personnalisé avec un bouton de fermeture en forme de croix. Le dialogue ne se ferme pas par un toucher à l'extérieur ; la croix ferme explicitement le dialogue et la touche Retour Android conserve son comportement habituel. Les deux boutons d'opération ont une largeur utile identique, une hauteur de 56 dp et des angles de 24 dp, identiques au rayon de la fenêtre du dialogue. Les couleurs restent liées aux attributs du thème pour l'interface, hormis le point d'alerte volontairement rouge.

Les fichiers XML ont été validés. Cette archive source ne contient toujours pas les fichiers Gradle racine (`gradlew`, `settings.gradle(.kts)`, `build.gradle(.kts)`) ni un Android SDK, donc une compilation complète n'a pas pu être lancée ici. Réintégrer les fichiers corrigés dans le projet AndroidIDE complet et relancer `:app:compileDebugJavaWithJavac`.


## Invitation lorsque le solde XTU principal est nul

HomeActivity vérifie le solde XTU principal renvoyé par le snapshot authentifié (`balance_xtu`, avec compatibilité sur l’ancien champ `msg`). Le contrôle utilise une comparaison décimale exacte et exclut entièrement `xtu_free.available` : XTU-Free ne déclenche jamais cette invitation. Tant qu’aucun solde XTU valide n’a été reçu, aucun dialogue n’est affiché. Lorsque le solde XTU principal vaut exactement zéro, une invitation bilingue propose d’ouvrir directement le dépôt BSC-USD, d’ouvrir le tiroir du compte pour afficher le QR code et le nom d’utilisateur OneX à communiquer à l’expéditeur, ou d’ignorer l’invitation. L’invitation n’est présentée qu’une fois par session HomeActivity et peut être fermée par le bouton Ignorer, la touche Retour ou un toucher à l’extérieur.

Les dialogues de HomeActivity sont sérialisés : les mises à jour des documents légaux, les annonces administratives, les dialogues de transfert, les dialogues d’authentification, la fenêtre des notifications et le tiroir de navigation ont priorité. L’invitation de solde nul attend que les surfaces bloquantes soient fermées. La décision et le solde ne sont pas enregistrés dans une base de données Android.

**Bouton « Recevoir d’un utilisateur OneX » :** le bouton ouvre le tiroir du compte. L’utilisateur y voit son nom OneX et son QR code personnel, que l’expéditeur peut scanner depuis son propre formulaire P2P. L’application n’envoie aucune demande de paiement et n’ouvre pas le formulaire de transfert sortant.

## FAQ et contact

La FAQ locale bilingue explique maintenant le fonctionnement de Profit ON/OFF, le ratio simplifié `XTU/Root`, l’affichage de `Start price` (base de cycle lorsque Profit est ON, prix individuel courant lorsqu’il est OFF), le `Current price` du système et l’équivalence de compte `1 XTU = 1 BSC-USD`, le démarrage et la réinitialisation d’un cycle, le taux individuel (jusqu’à 9 % avec le tfees de référence de 3 %), l’atteinte de la cible, le plafond de 300 XTU, la séparation XTU-Free, l’éligibilité au Marché des vendeurs (Profit OFF en `paused` ou `capped`, taux enregistré d’au moins 9 %, valorisation d’au moins 20 XTU ; un cycle `watching` est refusé), l’immobilisation de la réserve et les conditions d’annulation immédiate d’une campagne vendeur après 30 minutes révolues, si la réserve est entièrement intacte, avec saisie du mot de passe et obligation d’un nouveau cycle Profit à au moins 9 % après annulation, ainsi que les cas de désactivation automatique ou administrative. Les réponses précisent que ni le montant d’une hausse ni la durée d’un cycle ne sont garantis.

La page Contact recommande d’écrire au support OneX en français ou en anglais ; les utilisateurs qui préfèrent une autre langue peuvent préparer leur message à l’aide d’un outil de traduction. Les limites de contact et les avertissements de sécurité existants restent affichés.

## Seller button navigation — 22 December 2026

The Home action is labelled **Seller** / **Vendeur** and displays its badge in the dedicated Home badge container: `ON` (green) when a Seller campaign is active, `OFF` (grey) only after the server confirms that no campaign is active, and `?` (neutral) while the state is unknown or has not yet been received. Unknown is never interpreted as OFF and does not permit navigation to campaign creation.

The intermediate Seller choice dialog has been removed. Tapping the Home button navigates directly according to the latest server-confirmed state:

- `seller_campaign_active = false` (badge OFF): open the Seller campaign creation page (`ACTION_SELL`). The page and server still evaluate the 9% Profit requirement, minimum eligible principal, global campaign restrictions, cycle-use restrictions, and every other admission rule.
- `seller_campaign_active = true` (badge ON): open the active Seller campaign cancellation page (`ACTION_SELL_CANCEL`). That page displays the server-confirmed 30-minute wait and reserve-consumption state, and requires the account password when submitting cancellation.

If the Seller state has not yet been received from `/app/signin` or `/app/user-last-stock`, Home requests an authenticated account snapshot and waits before navigating. It never routes to campaign creation simply because the state is unknown. A 36-second timeout clears the pending navigation and displays a bilingual retry message. If another Home dialog is already due (for example, a legal update or administrative announcement), Seller navigation waits until that dialog is closed.

The badge is only a visual/navigation indicator, not an authorization. The creation and cancellation pages and server routes remain authoritative. The `?` state is displayed until the server confirms ON or OFF; no default OFF is assumed.

During an active Seller campaign, eligible BSC-USD deposits, incoming P2P XTU transfers and supported XTU deposit credits can still increase the main XTU balance under normal account, reserve and capacity rules. Profit operation grouping is held if the financial event occurred during Seller or if it is processed while Seller is active. These credits never start, reset or reactivate Profit and are not carried forward after campaign closure; a new qualifying operation processed after closure is required. Seller admission is possible only while Profit is already OFF (`paused` at target B or `capped` at the 300 XTU ceiling) and the recorded remuneration rate is at least 9%. Profit remains OFF throughout the active campaign. If OneX detects any legacy or inconsistent `watching` cycle alongside an active Seller campaign, the server stops it and freezes the current recognized individual price. XTU-Free remains separate. The server is authoritative for this hold and the state indicators. `profit_state_known` is independent from Seller state; Profit is ON only for a positive main principal with a persisted `watching` cycle, a still-watching effective price and no active Seller campaign. A confirmed zero main principal, paused/capped cycle or active Seller campaign is OFF; missing/unknown Profit state is `?` unless an active Seller campaign itself is explicitly confirmed. Seller has its own ON/OFF/? indicator. The Seller hold notice explains that new operation-driven cycles are blocked during the campaign; after closure, a fresh qualifying operation is required to start a new cycle.


## Seller notification and Debug Preview contract — 23 December 2026

The five Debug Preview notifications now mirror actual OneX server event producers. They use numeric notification IDs, valid server categories, exact reason codes, stable event-key shapes, valid UTC timestamps and safe metadata only (`reference`, `campaign_id`); they do not contain screen routes or tap actions. The preview does not invent a notification for an outgoing XTU P2P transfer or a standard disbursement. Its three unread samples represent a confirmed Seller campaign activation, a Seller sale with its BSC-USD payout finally confirmed, and a successful user-requested Seller campaign cancellation. The two read samples represent an incoming XTU P2P transfer and a confirmed individual-remuneration target transition. There is no separate notice when Seller reserve is consumed or when a payout is merely queued; the final BSC-USD confirmation is the single sale-success notification. All five remain in memory and are never inserted into Room or sent to `/app/notifications`.

The displayed DEBUG Preview balances are internally consistent with the current server valuation rules: 150 Root at a current system price of 1.145 XTU/Root equals 171.75 XTU, below the 300 XTU principal valuation ceiling. Profit remains `watching`/ON with a start reference of 1.100 XTU/Root and a target of 1.199 XTU/Root (9% above the start reference); Seller remains OFF. XTU-Free remains a separate balance and is not included in the principal ceiling.

Seller lifecycle notifications are committed transactionally by the server: campaign activation, seller-payout confirmation, user cancellation, global-expiry closure, and support-driven campaign closure. The Seller sale-success notice is consolidated with the final BSC-USD payout confirmation: no standalone notice is sent when reserve is consumed or when a payout is merely queued. The seller receives one success notification after on-chain settlement. It is not a notification for the sender of an ordinary outgoing P2P transfer. No standard outgoing P2P or disbursement notification is introduced.


## Historique et notifications — format et présentation

- Les identifiants d'activité historiques sont exposés, mémorisés et affichés comme des chaînes décimales exactement 20 chiffres (zéros à gauche). Le curseur initial vide est vingt zéros ; il n'est jamais un identifiant de transaction réel.
- La migration Room 2→3 met à niveau les identifiants et curseurs déjà stockés sans convertir les BIGINT non signés en `long` ou en `double`.
- Les notifications sont des messages informatifs dans la boîte de réception intégrée. Les toucher marque l'élément comme lu ; aucune notification n'ouvre une autre page.
- Le popup Home et la page complète affichent le titre et le corps entiers, avec hauteur dynamique et défilement lorsque nécessaire. Aucun texte n'est tronqué par une limite de lignes ou une ellipse.

## Android resource-linking fix

- `app/src/main/res/layout/row_notification.xml`: corrected both `android:breakStrategy` values from the invalid `highQuality` spelling to the Android resource enum `high_quality`.
- The notification title and body retain high-quality line breaking; this is a resource-value correction only and does not change notification behavior.

## Parité des frais P2P et confidentialité des soldes en PREVIEW

Le DEBUG PREVIEW utilise le taux de référence serveur `FEES=3`, soit 3 %. Les frais sont calculés sur le montant brut P2P et sont déduits uniquement du crédit net du destinataire. Le débit brut XTU demandé à l'expéditeur reste inchangé. Les opérations fictives suivent la structure de l'historique serveur : montant net crédité et frais payés par le destinataire. Dans l'historique, l'expéditeur voit son débit brut (montant net + frais), tandis que le destinataire voit son crédit net. Les libellés précisent explicitement que les frais sont à la charge du destinataire.

Les soldes XTU et Root sont masqués par défaut à l'ouverture de Home, y compris en DEBUG PREVIEW. L'utilisateur doit utiliser le bouton de visibilité pour les afficher.

## Politique de précision décimale (maximum 18 décimales)

Les montants affichés dans l'application et les montants du DEBUG PREVIEW utilisent une précision maximale de 18 décimales. Les zéros finaux sans valeur significative sont supprimés : `12.340000000000000000` devient `12.34`, et `12.000000000000000000` devient `12`. Les saisies financières restent limitées à 18 décimales par le filtre de saisie. `DecimalAmountFormatter` centralise cette règle ; `HomeActivity` limite aussi le formatage localisé à 18 décimales. `P2pTransferAmounts` conserve les précisions intermédiaires nécessaires au calcul puis normalise les valeurs renvoyées au rendu.

Les valeurs de calcul et les données historiques persistées ne sont pas pré-arrondies pour l'affichage. Les anciennes données locales à davantage de décimales sont normalisées au moment de leur présentation. La compilation complète Android doit être vérifiée dans le projet Gradle racine AndroidIDE.

## Decimal precision policy

Displayed amounts and DEBUG PREVIEW values use a maximum of 18 fractional digits. Insignificant trailing zeroes are removed (`12.340000000000000000` becomes `12.34`, and `12.000000000000000000` becomes `12`). Financial amount inputs are limited to 18 meaningful fractional digits. `DecimalAmountFormatter` centralizes the rule; localized Home balances are capped at 18 digits. P2P calculations preserve their intermediate precision, then normalize the presentation values returned for display.

Existing database/API values with more than 18 fractional digits are normalized when displayed; the app does not add zero padding to 18 places. Full Android compilation must still be verified from the complete AndroidIDE Gradle root.
