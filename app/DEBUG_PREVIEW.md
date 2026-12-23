# OneX Android — Debug UI Preview

The Debug UI Preview is a development-only entry point for inspecting application screens without signing in to a OneX account.

## Open the preview

1. Build and install the **Debug** variant of the Android app.
2. On the sign-in screen, long-press the normal **Sign in** button. A long-press listener is installed only in Debug builds; a normal tap continues to perform the regular sign-in flow.
3. Navigate through the Home screen, drawer, offline FAQ, the Contact OneX form (opened from the bottom of the FAQ), notification inbox, and account/XTU action forms. Transaction history remains available from the Home screen's recent-transactions section.

The preview entry control and persistent preview banners are intentionally absent from the UI. The preview state is still enforced internally and remains visually unobtrusive for interface screenshots.

## Safety boundaries

- The preview is enabled only when `BuildConfig.DEBUG` is true and the explicit preview intent flag is present.
- It does not create, simulate, or persist an authenticated OneX account session.
- The preview uses the reserved local identity `DEBUG-PREVIEW`; it does not use the last signed-in username.
- Balances and profile fields are shown as unavailable, not as fabricated account data.
- Home badge rendering is deliberately forced for visual verification: Seller shows `?`, the notification badge shows a test count of `3`, and the Transfer button shows its red new-deposit dot. These are presentation-only markers; they do not create notification rows, deposit records, balances, or financial data.
- History and the notification popup can display only local Room records scoped to `DEBUG-PREVIEW`; no sample financial or notification records are fabricated.
- Refresh, mark-as-read, account changes, deposits, transfers, seller-campaign submissions, withdrawals, and status checks are not sent to the OneX in preview mode.
- Form fields and client-side validation remain available for interface testing. The Contact OneX form can be opened from the FAQ, but its submission is blocked in preview mode.
- Normal sign-in and all authenticated behavior are unchanged. Release builds cannot activate this preview: the long-press listener is not installed, and the intent guard checks `BuildConfig.DEBUG`.
- No diagnostic test button is included. The standard failure/exception logging and bottom diagnostic banner remain available for real incidents.

## Build note

The source archive is the Android module snapshot. Build it from the complete OneX Android project root with its normal Gradle settings, version catalog, and wrapper files.

## Additional UI notes

- The Seller Market admission screen retains its seller/buyer privacy explanation in preview mode, followed by a visible preview-only notice.
- The deposit screen displays its participant-privacy explanation locally, including in preview mode; live deposit addresses and reserve figures remain unavailable in the preview.
- The XTU amount icon is used in the Transfer and Withdraw forms.
- Every financial action form offers a direct link to the offline FAQ; opening it preserves the Debug Preview flag.
- The Deposit screen labels its two modes BSC-USD and XTU-Free. The XTU-Free mode still asks for an eligible XTU return from the registered wallet; it does not ask for a separate XTU-Free token.
