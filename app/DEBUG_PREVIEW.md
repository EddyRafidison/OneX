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
- Home displays fictitious XTU and Root balances, Profit ON with sample Start/Current/Target prices, Seller OFF, and a fictitious drawer profile with a QR code for `EDDY-123456`.
- The notification toolbar badge shows `3` unread items. The popup displays at most the four latest notifications and shows **View all** only when more than four exist; the full inbox displays all five samples (three unread and two read). The Transfer button shows its red indicator dot. These are presentation-only markers.
- Home displays up to the three latest available transactions and shows **View all** only when the total exceeds three. The short Home list uses a vertical LinearLayout rather than a nested RecyclerView, so the enclosing Home ScrollView measures and displays all three rows. The full history screen displays all five in-memory transactions using fictitious usernames. Home search and direction filters navigate to the dedicated History screen, where they filter the same in-memory dataset.
- All balances, profile values, prices, notifications and history rows are created in memory only. They are not written to Room and are never sent to the server.
- Refresh, mark-as-read, account changes, deposits, transfers, seller-campaign submissions, withdrawals, and status checks are not sent to the OneX in preview mode.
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
