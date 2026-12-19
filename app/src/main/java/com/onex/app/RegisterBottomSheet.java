package com.onex.app;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ContentResolver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.TimeZone;

public class RegisterBottomSheet extends DialogFragment {
    // Declare state before launchers: their callbacks reference these fields.
    private TextInputEditText name, email, birth, address;
    private View sheetRoot;
    private MaterialAutoCompleteTextView nationality, residenceCountry;
    private MaterialAutoCompleteTextView nationalityCountryName, residenceCountryName;
    private TextInputEditText identityNumber, wallet, password, seed;
    private com.google.android.material.textfield.TextInputLayout walletLayout;
    private androidx.core.widget.NestedScrollView registerScroll;
    private View registrationProgressOverlay;
    private boolean registrationBusy;
    private boolean registrationReviewPassed;
    private String confirmedRegistrationSnapshot = "";
    private AlertDialog registrationReviewDialog;
    private final List<MaterialCheckBox> registrationReviewChecks = new ArrayList<>();
    private TextInputEditText identityType;
    private TextView identityRequirementHint;
    private String currentRequiredIdentityType = "";
    private String lastResolvedIdentityType = "";
    private TextView frontImageName, backImageName;
    private MaterialButton chooseFrontImage, chooseBackImage, submit;
    private android.widget.CheckBox legalConsent;
    private TextView termsLink;
    private TextView privacyLink;

    private String frontImageBase64 = "";
    private String backImageBase64 = "";
    private String frontImageFileName = "";
    private String backImageFileName = "";
    private String termsDocumentVersion = "";
    private String privacyDocumentVersion = "";
    private String termsDocumentLanguage = "";
    private String privacyDocumentLanguage = "";
    private boolean imageBusy;
    private boolean termsOpened;
    private boolean privacyOpened;
    private String pendingLegalDocument = "";
    private CountryCatalog countryCatalog;
    private String countryLanguage = "en";
    private boolean syncingCountryFields;

    private final ActivityResultLauncher<String[]> frontImagePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> handleImagePicked(uri, true));
    private final ActivityResultLauncher<String[]> backImagePicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> handleImagePicked(uri, false));
    private final ActivityResultLauncher<Intent> legalDocumentLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
                Intent data = result.getData();
                String completedDocument = data.getStringExtra(LegalActivity.EXTRA_DOCUMENT);
                String version = data.getStringExtra(LegalActivity.EXTRA_DOCUMENT_VERSION);
                String language = data.getStringExtra(LegalActivity.EXTRA_DOCUMENT_LANGUAGE);
                if (completedDocument == null || !completedDocument.equals(pendingLegalDocument)
                        || version == null || !version.matches("[a-f0-9]{64}")
                        || language == null || !("en".equals(language) || "fr".equals(language))) {
                    FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                            "Receiving the Terms/Privacy page result", 
                            new IllegalStateException("The legal document result was incomplete or invalid."));
                    return;
                }
                if ("terms".equals(completedDocument)) {
                    termsOpened = true;
                    termsDocumentVersion = version;
                    termsDocumentLanguage = language;
                    if (termsLink != null) termsLink.setText(R.string.terms_opened);
                    invalidateRegistrationReview();
                } else if ("privacy".equals(completedDocument)) {
                    privacyOpened = true;
                    privacyDocumentVersion = version;
                    privacyDocumentLanguage = language;
                    if (privacyLink != null) privacyLink.setText(R.string.privacy_opened);
                    invalidateRegistrationReview();
                }
            });

    @NonNull
    @Override
    public android.app.Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.ThemeOverlay_OneX_BottomSheetDialog);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_register, null, false);
        dialog.setContentView(view);
        sheetRoot = view;
        bindViews(view);
        dialog.setOnShowListener(ignored -> expandSheet(dialog));
        return dialog;
    }

    private void bindViews(View view) {
        name = view.findViewById(R.id.etFullName);
        email = view.findViewById(R.id.etEmail);
        birth = view.findViewById(R.id.etBirthDate);
        address = view.findViewById(R.id.etAddress);
        nationality = view.findViewById(R.id.etNationality);
        residenceCountry = view.findViewById(R.id.etResidenceCountry);
        nationalityCountryName = view.findViewById(R.id.actNationalityCountryName);
        residenceCountryName = view.findViewById(R.id.actResidenceCountryName);
        identityType = view.findViewById(R.id.etIdentityType);
        identityRequirementHint = view.findViewById(R.id.tvIdentityRequirementHint);
        identityNumber = view.findViewById(R.id.etIdentityNumber);
        wallet = view.findViewById(R.id.etWalletAddress);
        walletLayout = view.findViewById(R.id.tilWalletAddress);
        registerScroll = view.findViewById(R.id.registerScroll);
        registrationProgressOverlay = view.findViewById(R.id.registrationProgressOverlay);
        password = view.findViewById(R.id.etCreatePassword);
        seed = view.findViewById(R.id.etRecoverySeed);
        frontImageName = view.findViewById(R.id.tvFrontImageName);
        backImageName = view.findViewById(R.id.tvBackImageName);
        chooseFrontImage = view.findViewById(R.id.btnChooseFrontImage);
        chooseBackImage = view.findViewById(R.id.btnChooseBackImage);
        submit = view.findViewById(R.id.btnSubmitRegistration);
        legalConsent = view.findViewById(R.id.cbLegalConsent);

        // The document type is derived from the two selected countries, never chosen manually.
        identityType.setText("");
        identityType.setFocusable(false);
        identityType.setClickable(false);
        identityType.setCursorVisible(false);
        identityNumber.setEnabled(false);
        chooseFrontImage.setEnabled(false);
        chooseBackImage.setEnabled(false);
        identityRequirementHint.setVisibility(View.VISIBLE);

        birth.setOnClickListener(v -> showDatePicker());
        chooseFrontImage.setOnClickListener(v -> pickIdentityImage(true));
        chooseBackImage.setOnClickListener(v -> pickIdentityImage(false));
        submit.setOnClickListener(v -> submitRegistration());
        // Keep the paste action permanently available; wallet validation happens only on submit.
        walletLayout.setEndIconOnClickListener(v -> pasteWalletAddress());

        initializeCountrySelectors();
        installRegistrationReviewInvalidationWatchers();

        termsLink = view.findViewById(R.id.tvTermsLink);
        privacyLink = view.findViewById(R.id.tvPrivacyLink);
        termsLink.setOnClickListener(v -> openLegalDocument("terms"));
        privacyLink.setOnClickListener(v -> openLegalDocument("privacy"));
        legalConsent.setOnCheckedChangeListener((button, checked) -> {
            invalidateRegistrationReview();
            if (checked && (!termsOpened || !privacyOpened)) {
                button.setChecked(false);
                showMessage(getString(R.string.legal_required));
            }
        });
    }

    private void initializeCountrySelectors() {
        countryLanguage = requireContext()
                .getSharedPreferences("onex_app_preferences", android.content.Context.MODE_PRIVATE)
                .getString("language", "en");
        countryLanguage = "fr".equalsIgnoreCase(countryLanguage) ? "fr" : "en";

        try {
            countryCatalog = CountryCatalog.load(requireContext());
        } catch (java.io.IOException | org.json.JSONException error) {
            countryCatalog = null;
            FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                    "Loading the country catalog asset", error);
            return;
        }

        configureCountryPair(nationalityCountryName, nationality);
        configureCountryPair(residenceCountryName, residenceCountry);

        // Keep native Android detection as the first suggestion for residence only.
        String detectedCode = CountryDetector.detectResidenceCountryCode(requireContext());
        CountryCatalog.Country detectedCountry = countryCatalog.findByCode(detectedCode);
        if (detectedCountry != null
                && TextUtils.isEmpty(value(residenceCountry))
                && TextUtils.isEmpty(value(residenceCountryName))) {
            applyCountry(residenceCountryName, residenceCountry, detectedCountry);
        }
    }

    private void configureCountryPair(MaterialAutoCompleteTextView nameField,
                                      MaterialAutoCompleteTextView codeField) {
        ArrayAdapter<String> namesAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                countryCatalog.getNames(countryLanguage));
        nameField.setAdapter(namesAdapter);
        nameField.setThreshold(0);
        nameField.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && nameField.length() > 0) nameField.selectAll();
        });
        nameField.setOnClickListener(view -> nameField.showDropDown());
        nameField.setOnItemClickListener((parent, row, position, id) -> {
            Object selected = parent.getItemAtPosition(position);
            CountryCatalog.Country country = countryCatalog.findByName(
                    selected == null ? "" : selected.toString());
            if (country != null) applyCountry(nameField, codeField, country);
        });

        ArrayAdapter<String> codesAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_dropdown_item_1line, countryCatalog.getCodes());
        codeField.setAdapter(codesAdapter);
        codeField.setThreshold(0);
        codeField.setOnFocusChangeListener((view, hasFocus) -> {
            if (hasFocus && codeField.length() > 0) codeField.selectAll();
        });
        codeField.setOnClickListener(view -> codeField.showDropDown());
        codeField.setOnItemClickListener((parent, row, position, id) -> {
            Object selected = parent.getItemAtPosition(position);
            CountryCatalog.Country country = countryCatalog.findByCode(
                    selected == null ? "" : selected.toString());
            if (country != null) applyCountry(nameField, codeField, country);
        });

        nameField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable editable) {
                if (syncingCountryFields) return;
                CountryCatalog.Country country = countryCatalog.findByName(
                        editable == null ? "" : editable.toString());
                syncingCountryFields = true;
                codeField.setText(country == null ? "" : country.getCode(), false);
                syncingCountryFields = false;
                updateIdentityRequirement();
            }
        });

        codeField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable editable) {
                if (syncingCountryFields) return;
                String rawCode = editable == null ? "" : editable.toString().trim();
                String normalizedCode = rawCode.toUpperCase(Locale.ROOT);
                CountryCatalog.Country country = countryCatalog.findByCode(normalizedCode);
                syncingCountryFields = true;
                if (!rawCode.equals(normalizedCode)) {
                    codeField.setText(normalizedCode, false);
                    codeField.setSelection(codeField.length());
                }
                nameField.setText(country == null ? "" : country.getName(countryLanguage), false);
                syncingCountryFields = false;
                updateIdentityRequirement();
            }
        });
    }

    private void applyCountry(MaterialAutoCompleteTextView nameField,
                              MaterialAutoCompleteTextView codeField,
                              CountryCatalog.Country country) {
        if (country == null) return;
        syncingCountryFields = true;
        nameField.setText(country.getName(countryLanguage), false);
        codeField.setText(country.getCode(), false);
        syncingCountryFields = false;
        updateIdentityRequirement();
    }

    /** Automatically selects the legally required document once both country pairs are valid. */
    private void updateIdentityRequirement() {
        if (identityType == null || countryCatalog == null) return;

        String nationalityCode = selectedCountryCode(nationalityCountryName, nationality);
        String residenceCode = selectedCountryCode(residenceCountryName, residenceCountry);

        if (nationalityCode.isEmpty() || residenceCode.isEmpty()) {
            // Keep previously entered document data temporarily while a country field is edited.
            // The form cannot be submitted until both country/name pairs are valid again.
            currentRequiredIdentityType = "";
            identityType.setText("");
            identityNumber.setEnabled(false);
            setImageButtonsEnabled(false);
            identityRequirementHint.setVisibility(View.VISIBLE);
            return;
        }

        String requiredType = nationalityCode.equals(residenceCode) ? "NATIONAL_ID" : "PASSPORT";
        boolean changedFromLastResolvedType = !requiredType.equals(lastResolvedIdentityType);
        boolean previouslyResolved = !lastResolvedIdentityType.isEmpty();

        if (changedFromLastResolvedType && previouslyResolved) {
            identityNumber.setText("");
            clearSelectedIdentityPhotos();
            showMessage(getString(R.string.identity_document_rule_changed));
        }

        currentRequiredIdentityType = requiredType;
        lastResolvedIdentityType = requiredType;
        identityType.setText("PASSPORT".equals(requiredType)
                ? getString(R.string.passport) : getString(R.string.national_id));
        identityNumber.setEnabled(true);
        identityRequirementHint.setVisibility(View.GONE);
        setImageButtonsEnabled(!imageBusy);
    }

    private void clearSelectedIdentityPhotos() {
        frontImageBase64 = "";
        backImageBase64 = "";
        frontImageFileName = "";
        backImageFileName = "";
        if (frontImageName != null) frontImageName.setText(R.string.image_not_selected);
        if (backImageName != null) backImageName.setText(R.string.image_not_selected);
    }

    private void setCountrySelectorsEnabled(boolean enabled) {
        if (nationalityCountryName != null) nationalityCountryName.setEnabled(enabled);
        if (nationality != null) nationality.setEnabled(enabled);
        if (residenceCountryName != null) residenceCountryName.setEnabled(enabled);
        if (residenceCountry != null) residenceCountry.setEnabled(enabled);
    }

    /** Returns a code only when the visible country name and ISO code match the catalog. */
    private String selectedCountryCode(MaterialAutoCompleteTextView nameField,
                                       MaterialAutoCompleteTextView codeField) {
        if (countryCatalog == null) return "";
        CountryCatalog.Country byName = countryCatalog.findByName(value(nameField));
        CountryCatalog.Country byCode = countryCatalog.findByCode(value(codeField));
        if (byName == null || byCode == null || !byName.getCode().equals(byCode.getCode())) {
            return "";
        }
        return byCode.getCode();
    }

    private void expandSheet(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            ViewGroup.LayoutParams params = sheet.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            sheet.setLayoutParams(params);
            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
    }

    private void openLegalDocument(String document) {
        pendingLegalDocument = document;
        Intent intent = new Intent(requireContext(), LegalActivity.class);
        intent.putExtra(LegalActivity.EXTRA_DOCUMENT, document);
        legalDocumentLauncher.launch(intent);
    }

    private void showDatePicker() {
        // Use the same UTC calendar day as the OneX age policy.
        Calendar adultCutoffUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        adultCutoffUtc.set(Calendar.HOUR_OF_DAY, 0);
        adultCutoffUtc.set(Calendar.MINUTE, 0);
        adultCutoffUtc.set(Calendar.SECOND, 0);
        adultCutoffUtc.set(Calendar.MILLISECOND, 0);
        adultCutoffUtc.add(Calendar.YEAR, -18);

        Calendar pickerMaximumLocal = Calendar.getInstance();
        pickerMaximumLocal.clear();
        pickerMaximumLocal.set(adultCutoffUtc.get(Calendar.YEAR), adultCutoffUtc.get(Calendar.MONTH),
                adultCutoffUtc.get(Calendar.DAY_OF_MONTH), 23, 59, 59);
        DatePickerDialog picker = new DatePickerDialog(requireContext(), (datePicker, year, month, day) -> {
            birth.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day));
        }, adultCutoffUtc.get(Calendar.YEAR), adultCutoffUtc.get(Calendar.MONTH),
                adultCutoffUtc.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMaxDate(pickerMaximumLocal.getTimeInMillis());
        picker.show();
    }

    private void pickIdentityImage(boolean front) {
        if (imageBusy) return;
        if (currentRequiredIdentityType.isEmpty()) {
            showMessage(getString(R.string.identity_type_waiting_for_countries));
            return;
        }
        String[] mimeTypes = { "image/jpeg", "image/png", "image/webp" };
        setCountrySelectorsEnabled(false);
        try {
            if (front) frontImagePicker.launch(mimeTypes);
            else backImagePicker.launch(mimeTypes);
        } catch (RuntimeException error) {
            setCountrySelectorsEnabled(true);
            FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                    "Opening the identity document picker", error);
        }
    }

    private void handleImagePicked(@Nullable Uri uri, boolean front) {
        if (!isAdded()) return;
        if (uri == null) {
            setCountrySelectorsEnabled(true);
            return;
        }

        invalidateRegistrationReview();
        final String fileName = queryDisplayName(uri, front);
        imageBusy = true;
        if (front) {
            frontImageBase64 = "";
            frontImageFileName = "";
        } else {
            backImageBase64 = "";
            backImageFileName = "";
        }
        setImageButtonsEnabled(false);
        TextView statusView = front ? frontImageName : backImageName;
        statusView.setText(getString(R.string.processing_image, fileName));

        final Activity hostActivity = getActivity();
        if (hostActivity == null || hostActivity.isFinishing() || hostActivity.isDestroyed()) {
            imageBusy = false;
            setCountrySelectorsEnabled(true);
            setImageButtonsEnabled(true);
            return;
        }
        final android.content.Context appContext = hostActivity.getApplicationContext();
        new Thread(() -> {
            try {
                String encoded = ImageCompressor.toBase64(appContext, uri);
                hostActivity.runOnUiThread(() -> {
                    Activity currentActivity = getActivity();
                    if (!isAdded() || currentActivity == null
                            || currentActivity.isFinishing() || currentActivity.isDestroyed()) return;
                    String dataUri = "data:image/jpeg;base64," + encoded;
                    if (front) {
                        frontImageBase64 = dataUri;
                        frontImageFileName = fileName;
                        frontImageName.setText(getString(R.string.selected_file, fileName));
                    } else {
                        backImageBase64 = dataUri;
                        backImageFileName = fileName;
                        backImageName.setText(getString(R.string.selected_file, fileName));
                    }
                    imageBusy = false;
                    setCountrySelectorsEnabled(true);
                    setImageButtonsEnabled(true);
                });
            } catch (Exception error) {
                hostActivity.runOnUiThread(() -> {
                    Activity currentActivity = getActivity();
                    if (!isAdded() || currentActivity == null
                            || currentActivity.isFinishing() || currentActivity.isDestroyed()) return;
                    imageBusy = false;
                    if (front) {
                        frontImageBase64 = "";
                        frontImageFileName = "";
                    } else {
                        backImageBase64 = "";
                        backImageFileName = "";
                    }
                    setCountrySelectorsEnabled(true);
                    setImageButtonsEnabled(true);
                    statusView.setText(getString(R.string.image_not_selected));
                    FailureLogManager.recordJavaException(currentActivity.getApplicationContext(),
                            "Reading the selected identity document", error);
                });
            }
        }).start();
    }

    private void setImageButtonsEnabled(boolean enabled) {
        boolean canChoose = enabled && !currentRequiredIdentityType.isEmpty() && !imageBusy;
        if (chooseFrontImage != null) chooseFrontImage.setEnabled(canChoose);
        if (chooseBackImage != null) chooseBackImage.setEnabled(canChoose);
    }

    private String queryDisplayName(Uri uri, boolean front) {
        ContentResolver resolver = requireContext().getContentResolver();
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) {
                    String name = cursor.getString(column);
                    if (!TextUtils.isEmpty(name)) return name;
                }
            }
        } catch (RuntimeException error) {
            FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                    "Reading the selected identity document filename", error);
        }
        String fallback = uri.getLastPathSegment();
        if (!TextUtils.isEmpty(fallback)) return fallback;
        return getString(front ? R.string.default_front_filename : R.string.default_back_filename);
    }

    private void installRegistrationReviewInvalidationWatchers() {
        addReviewInvalidationWatcher(name);
        addReviewInvalidationWatcher(email);
        addReviewInvalidationWatcher(birth);
        addReviewInvalidationWatcher(address);
        addReviewInvalidationWatcher(nationalityCountryName);
        addReviewInvalidationWatcher(nationality);
        addReviewInvalidationWatcher(residenceCountryName);
        addReviewInvalidationWatcher(residenceCountry);
        addReviewInvalidationWatcher(identityType);
        addReviewInvalidationWatcher(identityNumber);
        addReviewInvalidationWatcher(wallet);
        // These credentials are not displayed in the review dialog, but changing them
        // after review must still invalidate the confirmation.
        addReviewInvalidationWatcher(password);
        addReviewInvalidationWatcher(seed);
    }

    private void addReviewInvalidationWatcher(TextView field) {
        if (field == null) return;
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable editable) {
                invalidateRegistrationReview();
            }
        });
    }

    private void invalidateRegistrationReview() {
        if (!registrationReviewPassed) return;
        registrationReviewPassed = false;
        confirmedRegistrationSnapshot = "";
        if (submit != null && !registrationBusy) {
            submit.setText(R.string.submit_registration);
        }
    }

    private String createRegistrationReviewSnapshot() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, value(name));
            updateDigest(digest, value(birth));
            updateDigest(digest, value(email).toLowerCase(Locale.ROOT));
            updateDigest(digest, value(address));
            updateDigest(digest, value(nationalityCountryName));
            updateDigest(digest, value(nationality).toUpperCase(Locale.ROOT));
            updateDigest(digest, value(residenceCountryName));
            updateDigest(digest, value(residenceCountry).toUpperCase(Locale.ROOT));
            updateDigest(digest, currentRequiredIdentityType);
            updateDigest(digest, value(identityNumber));
            updateDigest(digest, frontImageFileName);
            updateDigest(digest, frontImageBase64);
            updateDigest(digest, backImageFileName);
            updateDigest(digest, backImageBase64);
            updateDigest(digest, value(wallet));
            // Include hidden credentials in the snapshot without displaying them.
            updateDigest(digest, value(password));
            updateDigest(digest, value(seed));
            updateDigest(digest, termsDocumentVersion);
            updateDigest(digest, privacyDocumentVersion);
            updateDigest(digest, termsDocumentLanguage);
            updateDigest(digest, privacyDocumentLanguage);
            updateDigest(digest, legalConsent != null && legalConsent.isChecked() ? "accepted" : "not-accepted");
            byte[] bytes = digest.digest();
            StringBuilder hex = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return hex.toString();
        } catch (Exception error) {
            if (getContext() != null) {
                FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                        "Building the registration review fingerprint", error);
            }
            return "";
        }
    }

    private static void updateDigest(MessageDigest digest, String value) {
        String safeValue = value == null ? "" : value;
        byte[] bytes = safeValue.getBytes(StandardCharsets.UTF_8);
        int length = bytes.length;
        digest.update((byte) (length >>> 24));
        digest.update((byte) (length >>> 16));
        digest.update((byte) (length >>> 8));
        digest.update((byte) length);
        digest.update(bytes);
    }

    private void showRegistrationReviewDialog() {
        if (!isAdded() || getContext() == null) return;

        View content = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_registration_confirmation, null, false);
        LinearLayout items = content.findViewById(R.id.llRegistrationReviewItems);
        androidx.core.widget.NestedScrollView reviewScroll = content.findViewById(R.id.nsvRegistrationReview);
        if (items == null || reviewScroll == null) {
            FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                    "Building the registration review dialog",
                    new IllegalStateException("A required registration review view is missing."));
            return;
        }

        registrationReviewChecks.clear();
        addRegistrationReviewItem(items, getString(R.string.full_name), value(name), null);
        addRegistrationReviewItem(items, getString(R.string.birth_date), value(birth), null);
        addRegistrationReviewItem(items, getString(R.string.email), value(email).toLowerCase(Locale.ROOT), null);
        addRegistrationReviewItem(items, getString(R.string.residential_address), value(address), null);
        addRegistrationReviewItem(items, getString(R.string.nationality_country),
                getString(R.string.registration_review_country_value,
                        value(nationalityCountryName), value(nationality).toUpperCase(Locale.ROOT)), null);
        addRegistrationReviewItem(items, getString(R.string.residence_country),
                getString(R.string.registration_review_country_value,
                        value(residenceCountryName), value(residenceCountry).toUpperCase(Locale.ROOT)), null);
        addRegistrationReviewItem(items, getString(R.string.identity_type),
                "PASSPORT".equals(currentRequiredIdentityType)
                        ? getString(R.string.passport) : getString(R.string.national_id), null);
        addRegistrationReviewItem(items, getString(R.string.identity_number), value(identityNumber), null);
        addRegistrationReviewItem(items, getString(R.string.registration_review_front_photo),
                getString(R.string.registration_review_file, frontImageFileName), frontImageBase64);
        addRegistrationReviewItem(items, getString(R.string.registration_review_back_photo),
                getString(R.string.registration_review_file, backImageFileName), backImageBase64);
        addRegistrationReviewItem(items, getString(R.string.wallet_address), value(wallet), null);
        addRegistrationReviewItem(items, getString(R.string.terms_title),
                getString(R.string.registration_review_legal_status,
                        termsDocumentVersion.substring(0, Math.min(12, termsDocumentVersion.length()))), null);
        addRegistrationReviewItem(items, getString(R.string.privacy_title),
                getString(R.string.registration_review_legal_status,
                        privacyDocumentVersion.substring(0, Math.min(12, privacyDocumentVersion.length()))), null);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.registration_review_title)
                .setView(content)
                .setCancelable(true)
                .setPositiveButton(R.string.registration_review_correct, (ignored, which) -> { })
                .create();
        registrationReviewDialog = dialog;
        for (MaterialCheckBox checkBox : registrationReviewChecks) {
            checkBox.setOnCheckedChangeListener((button, checked) -> updateRegistrationReviewDialogButton(dialog));
        }
        dialog.setOnShowListener(ignored -> {
            android.widget.Button action = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (action != null) {
                action.setAllCaps(false);
                action.setOnClickListener(buttonView -> {
                    if (!areAllRegistrationReviewItemsChecked()) {
                        registrationReviewPassed = false;
                        confirmedRegistrationSnapshot = "";
                        dialog.dismiss();
                        showMessage(getString(R.string.registration_review_return));
                        return;
                    }
                    String snapshot = createRegistrationReviewSnapshot();
                    if (snapshot.isEmpty()) {
                        dialog.dismiss();
                        showMessage(getString(R.string.registration_review_changed));
                        return;
                    }
                    registrationReviewPassed = true;
                    confirmedRegistrationSnapshot = snapshot;
                    if (submit != null) submit.setText(R.string.create_account_button);
                    dialog.dismiss();
                });
                updateRegistrationReviewDialogButton(dialog);
            }

            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int screenHeightDp = (int) (metrics.heightPixels / metrics.density);
            int scrollHeightDp = Math.max(120, Math.min(360, screenHeightDp - 280));
            ViewGroup.LayoutParams scrollParams = reviewScroll.getLayoutParams();
            scrollParams.height = dp(scrollHeightDp);
            reviewScroll.setLayoutParams(scrollParams);

            if (dialog.getWindow() != null) {
                int width = Math.min(dp(560), metrics.widthPixels - dp(32));
                dialog.getWindow().setLayout(Math.max(dp(280), width),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        });
        dialog.setOnDismissListener(ignored -> {
            if (registrationReviewDialog == dialog) registrationReviewDialog = null;
        });
        dialog.show();
    }

    private void addRegistrationReviewItem(LinearLayout container, String label,
                                           String displayedValue, @Nullable String imageData) {
        MaterialCardView card = new MaterialCardView(requireContext());
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(8);
        card.setLayoutParams(cardParams);
        card.setRadius(dp(13));
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(MaterialColors.getColor(card, com.google.android.material.R.attr.colorOutlineVariant));
        card.setCardBackgroundColor(MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurfaceContainerLow));

        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(9), dp(10), dp(9));

        MaterialCheckBox checkBox = new MaterialCheckBox(requireContext());
        checkBox.setUseMaterialThemeColors(true);
        checkBox.setMinimumWidth(dp(44));
        checkBox.setMinimumHeight(dp(48));
        checkBox.setContentDescription(getString(R.string.registration_review_check_accessibility,
                label, displayedValue));
        row.addView(checkBox, new LinearLayout.LayoutParams(dp(44), dp(48)));
        registrationReviewChecks.add(checkBox);

        if (!TextUtils.isEmpty(imageData)) {
            ImageView preview = new ImageView(requireContext());
            preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.setContentDescription(getString(R.string.registration_review_photo_accessibility, label));
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(76), dp(76));
            previewParams.setMarginEnd(dp(10));
            Bitmap thumbnail = decodeRegistrationPhotoThumbnail(imageData);
            if (thumbnail != null) preview.setImageBitmap(thumbnail);
            row.addView(preview, previewParams);
        }

        LinearLayout textColumn = new LinearLayout(requireContext());
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setGravity(Gravity.CENTER_VERTICAL);
        TextView labelView = new TextView(requireContext());
        labelView.setText(label);
        labelView.setTextSize(12);
        labelView.setTypeface(labelView.getTypeface(), Typeface.BOLD);
        labelView.setTextColor(MaterialColors.getColor(labelView, com.google.android.material.R.attr.colorOnSurface));
        TextView valueView = new TextView(requireContext());
        valueView.setText(TextUtils.isEmpty(displayedValue) ? getString(R.string.required_field) : displayedValue);
        valueView.setTextSize(13);
        valueView.setTextColor(MaterialColors.getColor(valueView, com.google.android.material.R.attr.colorOnSurfaceVariant));
        valueView.setTextIsSelectable(true);
        valueView.setPadding(0, dp(3), 0, 0);
        textColumn.addView(labelView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        textColumn.addView(valueView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(textColumn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(row);
        container.addView(card);
    }

    @Nullable
    private Bitmap decodeRegistrationPhotoThumbnail(String dataUri) {
        try {
            int separator = dataUri == null ? -1 : dataUri.indexOf(',');
            if (separator < 0 || separator == dataUri.length() - 1) return null;
            byte[] bytes = Base64.decode(dataUri.substring(separator + 1), Base64.DEFAULT);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / sample > 360 || bounds.outHeight / sample > 360) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        } catch (OutOfMemoryError memoryError) {
            // Avoid allocating more memory while the device is under memory pressure.
            return null;
        } catch (RuntimeException decodeError) {
            if (getContext() != null) {
                FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                        "Decoding the registration identity thumbnail", decodeError);
            }
            return null;
        }
    }

    private boolean areAllRegistrationReviewItemsChecked() {
        if (registrationReviewChecks.isEmpty()) return false;
        for (MaterialCheckBox checkBox : registrationReviewChecks) {
            if (!checkBox.isChecked()) return false;
        }
        return true;
    }

    private void updateRegistrationReviewDialogButton(AlertDialog dialog) {
        if (dialog == null || !dialog.isShowing()) return;
        android.widget.Button action = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (action != null) {
            action.setText(areAllRegistrationReviewItemsChecked()
                    ? R.string.registration_review_confirm : R.string.registration_review_correct);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static boolean isAtLeast18YearsOld(String birthDateValue) {
        if (birthDateValue == null || !birthDateValue.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try {
            String[] parts = birthDateValue.split("-");
            int year = Integer.parseInt(parts[0]);
            if (year < 1900) return false;
            Calendar enteredDate = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
            enteredDate.clear();
            enteredDate.setLenient(false);
            enteredDate.set(year, Integer.parseInt(parts[1]) - 1,
                    Integer.parseInt(parts[2]), 0, 0, 0);
            enteredDate.set(Calendar.MILLISECOND, 0);
            long enteredMillis = enteredDate.getTimeInMillis();

            Calendar adultCutoff = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
            adultCutoff.set(Calendar.HOUR_OF_DAY, 0);
            adultCutoff.set(Calendar.MINUTE, 0);
            adultCutoff.set(Calendar.SECOND, 0);
            adultCutoff.set(Calendar.MILLISECOND, 0);
            adultCutoff.add(Calendar.YEAR, -18);
            return enteredMillis <= adultCutoff.getTimeInMillis();
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private void submitRegistration() {
        if (registrationBusy) return;
        if (imageBusy) {
            showMessage(getString(R.string.processing_both_images));
            return;
        }

        String fullName = value(name);
        String mail = value(email).toLowerCase(Locale.ROOT);
        String date = value(birth);
        String homeAddress = value(address);
        String nation = selectedCountryCode(nationalityCountryName, nationality);
        String residence = selectedCountryCode(residenceCountryName, residenceCountry);
        String nationName = value(nationalityCountryName);
        String residenceName = value(residenceCountryName);
        String type = currentRequiredIdentityType;
        String idNumber = value(identityNumber);
        String walletAddress = value(wallet);
        String pass = value(password);
        String recoverySeed = value(seed);

        if (!validateRegistrationFields(fullName, mail, date, homeAddress,
                nation, residence, nationName, residenceName, type, idNumber,
                walletAddress, pass, recoverySeed)) {
            return;
        }

        if (!registrationReviewPassed) {
            showRegistrationReviewDialog();
            return;
        }
        String currentReviewSnapshot = createRegistrationReviewSnapshot();
        if (currentReviewSnapshot.isEmpty() || !currentReviewSnapshot.equals(confirmedRegistrationSnapshot)) {
            invalidateRegistrationReview();
            showMessage(getString(R.string.registration_review_changed));
            showRegistrationReviewDialog();
            return;
        }

        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
            return;
        }
        if (!ApiClient.hasValidatedInternet(requireContext())) {
            Activity host = getActivity();
            showNetworkUnavailableOnSheet(host);
            return;
        }

        String backendIdentityType = nation.equals(residence) ? "NATIONAL_ID" : "PASSPORT";
        try {
            JSONObject payload = new JSONObject()
                    .put("name", fullName)
                    .put("email", mail)
                    .put("birth", date)
                    .put("addr", homeAddress)
                    // OneX contract: each ISO alpha-2 code is submitted with its selected catalog name.
                    .put("nationality", nation.toUpperCase(Locale.ROOT))
                    .put("nationalityCountryName", nationName)
                    .put("residenceCountry", residence.toUpperCase(Locale.ROOT))
                    .put("residenceCountryName", residenceName)
                    .put("identityType", backendIdentityType)
                    .put("identityNumber", idNumber)
                    .put("identityImage1", frontImageBase64)
                    .put("identityImage2", backImageBase64)
                    .put("identityImage1Name", frontImageFileName)
                    .put("identityImage2Name", backImageFileName)
                    .put("termsAccepted", true)
                    .put("privacyAccepted", true)
                    .put("registrationDetailsConfirmed", true)
                    .put("termsVersion", termsDocumentVersion)
                    .put("privacyVersion", privacyDocumentVersion)
                    .put("termsLanguage", termsDocumentLanguage)
                    .put("privacyLanguage", privacyDocumentLanguage)
                    .put("clientVersion", BuildConfig.VERSION_NAME)
                    .put("pswd", pass)
                    .put("seed", recoverySeed)
                    .put("wallet_address", walletAddress);

            final Activity hostActivity = getActivity();
            if (hostActivity == null || hostActivity.isFinishing() || hostActivity.isDestroyed()) {
                setRegistrationBusy(false);
                return;
            }
            setRegistrationBusy(true);
            new Thread(() -> {
                JSONObject response;
                try {
                    response = ApiClient.post("/app/signup", payload);
                } catch (Exception error) {
                    if (!ApiClient.isNetworkUnavailable(error)) {
                        FailureLogManager.recordRequestException(hostActivity.getApplicationContext(),
                                "/app/signup", error);
                    }
                    response = new JSONObject();
                    try {
                        response.put("auth", ApiClient.isNetworkUnavailable(error) ? "no_internet" : "error");
                        response.put("msg", error.getMessage() == null ? "error" : error.getMessage());
                    } catch (Exception payloadError) {
                        FailureLogManager.recordJavaException(hostActivity.getApplicationContext(),
                                "Building the registration failure response", payloadError);
                    }
                }
                JSONObject finalResponse = response;
                hostActivity.runOnUiThread(() -> {
                    Activity currentActivity = getActivity();
                    if (!isAdded() || currentActivity == null
                            || currentActivity.isFinishing() || currentActivity.isDestroyed()) return;
                    setRegistrationBusy(false);
                    if ("ok".equals(finalResponse.optString("msg"))) {
                        String maskedEmail = finalResponse.optString("masked_email", "").trim();
                        String successMessage = maskedEmail.isEmpty()
                                ? getString(R.string.signup_success)
                                : getString(R.string.signup_success_to, maskedEmail);
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showSuccessMessage(successMessage);
                        }
                        dismissAllowingStateLoss();
                    } else if ("account_created_email_failed".equals(finalResponse.optString("auth"))) {
                        dismissAllowingStateLoss();
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showApiError(finalResponse, true);
                        }
                    } else if ("legal_documents_updated".equals(finalResponse.optString("auth"))) {
                        invalidateRegistrationReview();
                        termsOpened = false;
                        privacyOpened = false;
                        termsDocumentVersion = "";
                        privacyDocumentVersion = "";
                        legalConsent.setChecked(false);
                        termsLink.setText(R.string.read_terms);
                        privacyLink.setText(R.string.read_privacy);
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showSuccessMessage(
                                    getString(R.string.legal_documents_updated));
                        }
                    } else if ("registration_review_required".equals(finalResponse.optString("auth"))) {
                        invalidateRegistrationReview();
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showApiError(finalResponse, true);
                        } else {
                            FailureLogManager.recordServerFailure(currentActivity.getApplicationContext(),
                                    "/app/signup", "The registration review must be completed again.");
                        }
                    } else if ("identity_storage_unavailable".equals(finalResponse.optString("auth"))
                            || "age_restriction".equals(finalResponse.optString("auth"))) {
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showApiError(finalResponse, true);
                        } else {
                            FailureLogManager.recordServerFailure(currentActivity.getApplicationContext(),
                                    "/app/signup", finalResponse.optString("auth", "Registration rejected."));
                        }
                    } else {
                        if (currentActivity instanceof MainActivity) {
                            ((MainActivity) currentActivity).showApiError(finalResponse, true);
                        }
                    }
                });
            }, "OneX-Registration").start();
        } catch (Exception error) {
            setRegistrationBusy(false);
            FailureLogManager.recordJavaException(requireContext().getApplicationContext(),
                    "Starting the registration request", error);
        }
    }

    /** Checks all missing fields first, then all malformed values, both in visual top-to-bottom order. */
    private boolean validateRegistrationFields(String fullName, String mail, String date,
                                               String homeAddress, String nation, String residence,
                                               String nationName, String residenceName, String type,
                                               String idNumber, String walletAddress, String pass,
                                               String recoverySeed) {
        List<String> missing = new ArrayList<>();
        View firstMissing = null;

        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(fullName),
                getString(R.string.full_name), name);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(mail),
                getString(R.string.email), email);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(date),
                getString(R.string.birth_date), birth);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(homeAddress),
                getString(R.string.residential_address), address);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(nationName),
                getString(R.string.nationality_country), nationalityCountryName);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(value(nationality)),
                getString(R.string.nationality_iso_code_field), nationality);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(residenceName),
                getString(R.string.residence_country), residenceCountryName);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(value(residenceCountry)),
                getString(R.string.residence_iso_code_field), residenceCountry);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(type),
                getString(R.string.identity_type), identityType);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(idNumber),
                getString(R.string.identity_number), identityNumber);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(frontImageBase64),
                getString(R.string.identity_front_label), chooseFrontImage);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(backImageBase64),
                getString(R.string.identity_back_label), chooseBackImage);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(walletAddress),
                getString(R.string.wallet_address), wallet);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(pass),
                getString(R.string.create_password), password);
        firstMissing = collectMissing(missing, firstMissing, TextUtils.isEmpty(recoverySeed),
                getString(R.string.recovery_seed), seed);
        firstMissing = collectMissing(missing, firstMissing, !termsOpened,
                getString(R.string.read_terms), termsLink);
        firstMissing = collectMissing(missing, firstMissing, !privacyOpened,
                getString(R.string.read_privacy), privacyLink);
        firstMissing = collectMissing(missing, firstMissing, !legalConsent.isChecked(),
                getString(R.string.legal_consent), legalConsent);

        if (!missing.isEmpty()) {
            scrollToField(firstMissing);
            showMessage(getString(R.string.missing_fields_prefix, TextUtils.join(", ", missing)));
            return false;
        }

        List<String> invalid = new ArrayList<>();
        View firstInvalid = null;

        if (!isValidEmailAddress(mail)) {
            invalid.add(getString(R.string.email));
            if (firstInvalid == null) firstInvalid = email;
        }
        if (!isAtLeast18YearsOld(date)) {
            invalid.add(getString(R.string.birth_date_age_restriction));
            if (firstInvalid == null) firstInvalid = birth;
        }
        if (nation.isEmpty()) {
            invalid.add(getString(R.string.nationality_country));
            if (firstInvalid == null) firstInvalid = nationalityCountryName;
        }
        if (residence.isEmpty()) {
            invalid.add(getString(R.string.residence_country));
            if (firstInvalid == null) firstInvalid = residenceCountryName;
        }
        String expectedIdentityType = nation.isEmpty() || residence.isEmpty()
                ? "" : (nation.equals(residence) ? "NATIONAL_ID" : "PASSPORT");
        if (!expectedIdentityType.isEmpty() && !expectedIdentityType.equals(type)) {
            invalid.add(getString(R.string.identity_type));
            if (firstInvalid == null) firstInvalid = identityType;
        }
        if (!isProbablyValidBscAddress(walletAddress)) {
            invalid.add(getString(R.string.wallet_address));
            if (firstInvalid == null) firstInvalid = wallet;
        }
        if (pass.length() < 8 || pass.length() > 16) {
            invalid.add(getString(R.string.create_password));
            if (firstInvalid == null) firstInvalid = password;
        }
        if (recoverySeed.length() < 10 || recoverySeed.length() > 50) {
            invalid.add(getString(R.string.recovery_seed));
            if (firstInvalid == null) firstInvalid = seed;
        }
        if (!termsOpened || !privacyOpened || !legalConsent.isChecked()
                || !termsDocumentVersion.matches("[a-f0-9]{64}")
                || !privacyDocumentVersion.matches("[a-f0-9]{64}")) {
            invalid.add(getString(R.string.legal_consent));
            if (firstInvalid == null) firstInvalid = legalConsent;
        }

        if (!invalid.isEmpty()) {
            scrollToField(firstInvalid);
            showMessage(getString(R.string.invalid_fields_prefix, TextUtils.join(", ", invalid)));
            return false;
        }
        return true;
    }

    private View collectMissing(List<String> missing, View firstMissing, boolean isMissing,
                                String label, View field) {
        if (isMissing) {
            missing.add(label);
            if (firstMissing == null) return field;
        }
        return firstMissing;
    }

    private void scrollToField(View field) {
        if (field == null || registerScroll == null) return;
        Rect bounds = new Rect();
        field.getDrawingRect(bounds);
        registerScroll.offsetDescendantRectToMyCoords(field, bounds);
        int topPadding = (int) (24 * getResources().getDisplayMetrics().density);
        registerScroll.smoothScrollTo(0, Math.max(0, bounds.top - topPadding));
    }

    private void setRegistrationBusy(boolean value) {
        registrationBusy = value;
        if (submit != null) {
            submit.setEnabled(!value);
            submit.setText(value ? R.string.submitting_registration
                    : (registrationReviewPassed ? R.string.create_account_button : R.string.submit_registration));
        }
        if (registrationProgressOverlay != null) {
            registrationProgressOverlay.setVisibility(value ? View.VISIBLE : View.GONE);
        }
        setCancelable(!value);
        if (getDialog() instanceof BottomSheetDialog) {
            ((BottomSheetDialog) getDialog()).setCanceledOnTouchOutside(!value);
        }
    }

    private void pasteWalletAddress() {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null || !clipboard.hasPrimaryClip() || clipboard.getPrimaryClip() == null
                || clipboard.getPrimaryClip().getItemCount() == 0) {
            showMessage(getString(R.string.clipboard_empty));
            return;
        }
        CharSequence copied = clipboard.getPrimaryClip().getItemAt(0).coerceToText(requireContext());
        String candidate = copied == null ? "" : copied.toString().trim();
        if (candidate.isEmpty()) {
            showMessage(getString(R.string.clipboard_empty));
            return;
        }
        wallet.setText(candidate);
        // The EditText enforces android:maxLength="42", so a longer clipboard value
        // may be truncated by its InputFilter. Move the cursor to the actual text end,
        // not to the original clipboard length (which can exceed the field length).
        wallet.setSelection(wallet.length());
    }

    private static boolean isProbablyValidBscAddress(String address) {
        if (address == null || !address.matches("(?i)^0x[a-f0-9]{40}$")) return false;
        return !address.matches("(?i)^0x0{40}$");
    }

    private static boolean isValidEmailAddress(String emailAddress) {
        if (emailAddress == null || emailAddress.length() > 254
                || emailAddress.codePoints().anyMatch(cp -> Character.isWhitespace(cp) || Character.isSpaceChar(cp))) {
            return false;
        }
        int at = emailAddress.indexOf('@');
        if (at <= 0 || at != emailAddress.lastIndexOf('@') || at == emailAddress.length() - 1) return false;
        String local = emailAddress.substring(0, at);
        String domain = emailAddress.substring(at + 1);
        if (local.length() > 64 || local.startsWith(".") || local.endsWith(".") || local.contains("..")
                || !local.matches("[\\p{L}\\p{N}.!#$%&'*+/=?^_`{|}~-]+") || domain.length() > 253) {
            return false;
        }
        String[] labels = domain.split("\\.", -1);
        if (labels.length < 2) return false;
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63
                    || !label.matches("^[\\p{L}\\p{N}](?:[\\p{L}\\p{N}\\p{M}-]*[\\p{L}\\p{N}\\p{M}])?$")) return false;
        }
        return true;
    }

    private void showNetworkUnavailableOnSheet(@Nullable Activity host) {
        if (host == null || host.isFinishing() || host.isDestroyed()) return;
        View anchor = sheetRoot != null ? sheetRoot : getView();
        if (host instanceof MainActivity && anchor != null) {
            ((MainActivity) host).showNetworkUnavailable(anchor);
        } else {
            AppFeedback.showNetworkUnavailableSnackbar(host, anchor);
        }
    }

    private void showMessage(String message) {
        if (getString(R.string.internet_unavailable).equals(message)) {
            Activity host = getActivity();
            showNetworkUnavailableOnSheet(host);
            return;
        }
        View anchor = getView();
        if (anchor != null) Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).show();
    }

    private static String value(TextView field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            expandSheet((BottomSheetDialog) getDialog());
            FailureBannerController.registerDialogHost(getActivity(), getDialog());
            Activity host = getActivity();
            View anchor = sheetRoot != null ? sheetRoot : getView();
            if (host instanceof MainActivity && anchor != null) {
                ((MainActivity) host).showNetworkUnavailable(anchor);
            }
        }
    }

    @Override
    public void onStop() {
        Activity host = getActivity();
        View anchor = sheetRoot != null ? sheetRoot : getView();
        if (host instanceof MainActivity) {
            ((MainActivity) host).clearNetworkUnavailableAnchor(anchor);
        }
        FailureBannerController.unregisterDialogHost(getDialog());
        super.onStop();
    }
}
