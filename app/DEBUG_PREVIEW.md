# OneX Android — Debug UI Preview

The Debug UI Preview is a development-only entry point for inspecting application screens without signing in to a OneX account.

## Open the preview

1. Build and install the **Debug** variant of the Android app.
2. On the sign-in screen, long-press the normal **Sign in** button. A long-press listener is installed only in Debug builds; a normal tap continues to perform the regular sign-in flow.
3. Navigate through the Home screen, drawer, offline FAQ, the Contact OneX form (opened from the bottom of the FAQ), notification inbox, and account/XTU action forms. Transaction history remains available from the Home screen's recent-transactions section.

The preview entry control is hidden from normal UI use. The preview screens intentionally use normal account wording and do not display a preview or developer banner. The mode remains identifiable to developers from the build variant, launch flag, and in-memory data source.

## Safety boundaries

- The preview is enabled only when `BuildConfig.DEBUG` is true and the explicit preview intent flag is present.
- It does not create, simulate, or persist an authenticated OneX account session.
- The preview uses the fictitious local identity `EDDY-123456`; it never uses the last signed-in username.
- Home displays internally consistent fictitious balances (150 Root and 171.75 XTU at the sample 1.145 XTU/Root system price), Profit ON with sample Start/Current/Target prices, Seller OFF, and a fictitious drawer profile with a QR code for `EDDY-123456`. The sample principal valuation remains below the 300 XTU ceiling, so the `watching` Profit state is valid.
- The notification toolbar badge shows `3` unread items. The popup displays at most the four latest notifications and shows **View all** only when more than four exist; the full inbox displays all five samples (three unread and two read). The samples use numeric notification IDs and only server-supported event categories/reason codes: confirmed Seller sale and BSC-USD payout (`seller_payout_confirmed`, event key `seller-payout:910005:confirmed`), Seller campaign activation (`seller_campaign_activated`), user cancellation (`seller_campaign_cancelled_by_user`), incoming XTU transfer (`incoming_xtu_transfer`), and a confirmed individual remuneration target (`individual_remuneration_target_reached`). No separate `seller_sale_successful` or payout-queued notice is fabricated: the final BSC-USD confirmation is the single success notification for that sale. The Transfer button shows its red indicator dot. These are presentation-only markers.
- Preview history transaction IDs are positive decimal strings matching the server's `activities.id` format (`BIGINT UNSIGNED`, exactly 20 digits with leading zeroes, maximum numeric value `18446744073709551615`); source values range from `920005` through `920001` before fixed-width formatting. The empty-history incremental cursor sentinel is twenty zeroes and is never used as a transaction ID.
- Home displays up to the three latest available transactions and shows **View all** only when the total exceeds three. The short Home list uses a vertical LinearLayout rather than a nested RecyclerView, so the enclosing Home ScrollView measures and displays all three rows. The full history screen displays all five in-memory transactions using fictitious usernames. Home search and direction filters navigate to the dedicated History screen, where they filter the same in-memory dataset.
- All balances, profile values, prices, notifications and history rows are created in memory only. They are not written to Room and are never sent to the server.
- Refresh, mark-as-read, account changes, deposits, transfers, seller-campaign submissions, withdrawals, and status checks are not sent to the OneX in preview mode. No notification is fabricated for an outgoing P2P transfer or a standard disbursement; the preview mirrors only transaction types the server actually creates.
- Form fields and client-side validation remain available for interface testing. The Contact OneX form can be opened from the FAQ, but its submission is blocked in preview mode.
- Normal sign-in and all authenticated behavior are unchanged. Release builds cannot activate this preview: the long-press listener is not installed, and the intent guard checks `BuildConfig.DEBUG`.
- No diagnostic test button is included. The standard failure/exception logging and bottom diagnostic banner remain available for real incidents.

## Build note

The source archive is the Android module snapshot. Build it from the complete OneX Android project root with its normal Gradle settings, version catalog, and wrapper files.

## Additional UI notes

- The Seller Market admission screen retains its seller/buyer privacy explanation. Internal mode markers are not displayed.
- The deposit screen displays its participant-privacy explanation locally, including in preview mode; live deposit addresses and reserve figures remain unavailable in the preview.
- The XTU amount icon is used in the Transfer and Withdraw forms.
- Every financial action form offers a direct link to the offline FAQ; opening it preserves the Debug Preview flag.
- The Deposit screen labels its two modes BSC-USD and XTU-Free. The XTU-Free mode still asks for an eligible XTU return from the registered wallet; it does not ask for a separate XTU-Free token.


## Fictitious Home dashboard dataset

The developer-only Home preview is populated with in-memory data only: XTU and Root balances, Profit ON with Start/Current/Target prices, Seller OFF, a red Transfer dot, five notifications (three unread and two read), five history transactions, and a fictional drawer profile/QR username `EDDY-123456`. Home shows the three most recent transactions; **View all** appears only when more than three exist and opens the full list. The notification popup shows the four most recent items; **View all** appears only when more than four exist and opens the full inbox. Home history search opens the dedicated History screen. No preview value is written to Room or sent to the server, including when the full history or notification screen is opened. The user interface contains no visible mode marker.


## Transaction history presentation

- Home shows up to the three newest available transactions under the persistent **Recent transactions / Transactions récentes** heading.
- When no transactions are available, the message is **No transactions available / Aucune transaction disponible**.
- In Debug Preview, the dedicated History screen renders all five in-memory sample transactions as children of its own vertical ScrollView. This bypasses RecyclerView pagination/measurement in preview mode; production continues to use the paged RecyclerView backed by Room.
- Preview transactions are never written to Room or sent to the server.


Profile display conventions: the fictitious preview legal name is rendered in uppercase (`EDDY RAFIDISON`), matching server-normalized registration names. The date of birth uses the server format `YYYY/MM/DD` (`1994/05/12`) in every app language.


## Server-aligned sample state

The preview balance values are deliberately consistent with the server model: principal = 150 Root, system price = 1.145 XTU/Root, and principal valuation = 171.75 XTU. This stays below the server's 300 XTU ceiling, so Profit can validly remain ON (`watching`) while Seller is confirmed OFF. The Profit target is 1.199 XTU/Root, exactly 9% above the 1.100 XTU/Root cycle reference. The separate 45 XTU-Free sample is not included in the principal ceiling.


## Historique et notifications

Les cinq identifiants de transaction du jeu de prévisualisation sont normalisés en 20 chiffres, avec zéros à gauche, exactement comme les réponses historiques du serveur. Les notifications de prévisualisation utilisent les mêmes textes complets que les lignes réelles et leur appui marque uniquement l'élément comme lu ; aucune navigation n'est déclenchée.


## Historique et notifications

Les identifiants de transaction du jeu de prévisualisation sont normalisés en exactement 20 chiffres décimaux avec des zéros à gauche, comme les identifiants renvoyés par l'API OneX. Les notifications ont un texte intégral, avec retour à la ligne et hauteur dynamique dans le popup Home comme dans la boîte de réception complète. Appuyer sur une notification la marque uniquement comme lue ; elle ne permet jamais d'ouvrir OneX ni une autre page. Les textes hérités contenant une instruction de navigation sont nettoyés avant affichage.

## P2P fee and balance privacy parity

- Preview P2P examples use the server reference fee rate `FEES=3` (3%). The sender's requested gross XTU amount is converted at the sender individual price; the recipient fee is calculated on that gross amount and deducted only from the recipient's net credit. The sender's gross debit is unchanged.
- Preview history data follows the server activity shape: `amount` is the recipient's net initial-asset credit and `fees` is the recipient-paid fee. The displayed sender debit is reconstructed as net amount plus recipient fee; the recipient sees the net amount credited. Compact P2P history rows show only the fee multiplier (`Recipient fees: ×0.03` for 3%), not an XTU fee calculation. The detailed transaction dialog continues to show the actual calculated fee amounts. The server history API exposes the historical `recipient_fee_rate_percent` derived from each activity's stored net and fee amounts and rounded HALF_UP to the nearest whole percentage because OneX applies whole-number fee rates; older cached rows use the same rule. The compact multiplier is rounded HALF_UP to two fractional digits (for example, 2.97% => ×0.03).
- The five sample gross XTU transfers are 35.5, 80, 120, 12.75 and 5. Their respective recipient fees are 1.065, 2.4, 3.6, 0.3825 and 0.15 XTU (3% of gross).
- Home balances (XTU and Root) remain masked when Home opens in Debug Preview, exactly like a normal session. The user must tap the eye control to reveal them. The preview re-applies this default whenever the Home preview is initialized.


## Decimal display precision

PREVIEW calculations keep full intermediate precision, but all displayed P2P amount, fee and price strings are rounded to at most 18 fractional digits and stripped of insignificant trailing zeroes. The preview individual price is represented as `1.145`, not a 30-place zero-padded literal. No financial database value is changed by this display rule.
