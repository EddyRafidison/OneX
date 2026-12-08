package com.onex.app;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.ContentResolver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;

public class RegisterBottomSheet extends DialogFragment {
    // Declare state before launchers: their callbacks reference these fields.
    private TextInputEditText name, email, birth, address;
    private MaterialAutoCompleteTextView nationality, residenceCountry;
    private MaterialAutoCompleteTextView nationalityCountryName, residenceCountryName;
    private TextInputEditText identityNumber, wallet, password, seed;
    private com.google.android.material.textfield.TextInputLayout walletLayout;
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
                    showMessage(getString(R.string.legal_load_failed));
                    return;
                }
                if ("terms".equals(completedDocument)) {
                    termsOpened = true;
                    termsDocumentVersion = version;
                    termsDocumentLanguage = language;
                    if (termsLink != null) termsLink.setText(R.string.terms_opened);
                } else if ("privacy".equals(completedDocument)) {
                    privacyOpened = true;
                    privacyDocumentVersion = version;
                    privacyDocumentLanguage = language;
                    if (privacyLink != null) privacyLink.setText(R.string.privacy_opened);
                }
            });

    @NonNull
    @Override
    public android.app.Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.ThemeOverlay_OneX_BottomSheetDialog);
        View view = LayoutInflater.from(requireContext()).inflate(R.layout.sheet_register, null, false);
        dialog.setContentView(view);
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
        walletLayout.setEndIconOnClickListener(v -> pasteWalletAddress());
        wallet.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (walletLayout.getError() != null && isProbablyValidBscAddress(s.toString().trim())) {
                    walletLayout.setError(null);
                }
            }
            @Override public void afterTextChanged(Editable editable) { }
        });

        initializeCountrySelectors();

        termsLink = view.findViewById(R.id.tvTermsLink);
        privacyLink = view.findViewById(R.id.tvPrivacyLink);
        termsLink.setOnClickListener(v -> openLegalDocument("terms"));
        privacyLink.setOnClickListener(v -> openLegalDocument("privacy"));
        legalConsent.setOnCheckedChangeListener((button, checked) -> {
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
            showMessage(getString(R.string.country_list_unavailable));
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
        Calendar adultCutoff = Calendar.getInstance();
        adultCutoff.add(Calendar.YEAR, -18);
        DatePickerDialog picker = new DatePickerDialog(requireContext(), (datePicker, year, month, day) -> {
            birth.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day));
        }, adultCutoff.get(Calendar.YEAR), adultCutoff.get(Calendar.MONTH), adultCutoff.get(Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMaxDate(adultCutoff.getTimeInMillis());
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
            showMessage(getString(R.string.network_error));
        }
    }

    private void handleImagePicked(@Nullable Uri uri, boolean front) {
        if (!isAdded()) return;
        if (uri == null) {
            setCountrySelectorsEnabled(true);
            return;
        }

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

        final android.content.Context appContext = requireContext().getApplicationContext();
        new Thread(() -> {
            try {
                String encoded = ImageCompressor.toBase64(appContext, uri);
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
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
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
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
                    String message = error.getMessage() == null
                            ? getString(R.string.network_error) : error.getMessage();
                    showMessage(message);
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
        } catch (RuntimeException ignored) { }
        String fallback = uri.getLastPathSegment();
        if (!TextUtils.isEmpty(fallback)) return fallback;
        return getString(front ? R.string.default_front_filename : R.string.default_back_filename);
    }

    private void submitRegistration() {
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

        if (TextUtils.isEmpty(fullName) || TextUtils.isEmpty(mail) || TextUtils.isEmpty(date)
                || TextUtils.isEmpty(homeAddress)
                || TextUtils.isEmpty(type) || TextUtils.isEmpty(idNumber) || TextUtils.isEmpty(walletAddress)
                || TextUtils.isEmpty(pass) || TextUtils.isEmpty(recoverySeed)
                || TextUtils.isEmpty(frontImageBase64) || TextUtils.isEmpty(backImageBase64)) {
            showMessage(getString(R.string.required_field));
            return;
        }
        if (!isValidEmailAddress(mail)) {
            showMessage(getString(R.string.invalid_email));
            return;
        }
        if (pass.length() < 8 || pass.length() > 16) {
            showMessage(getString(R.string.invalid_password_length));
            return;
        }
        if (recoverySeed.length() < 10 || recoverySeed.length() > 50) {
            showMessage(getString(R.string.invalid_seed_length));
            return;
        }
        if (nation.isEmpty() || residence.isEmpty()) {
            showMessage(getString(R.string.country_pair_invalid));
            return;
        }
        String expectedIdentityType = nation.equals(residence) ? "NATIONAL_ID" : "PASSPORT";
        if (!expectedIdentityType.equals(type)) {
            showMessage(getString(R.string.identity_type_waiting_for_countries));
            return;
        }
        if (!termsOpened || !privacyOpened || !legalConsent.isChecked()
                || !termsDocumentVersion.matches("[a-f0-9]{64}")
                || !privacyDocumentVersion.matches("[a-f0-9]{64}")) {
            showMessage(getString(R.string.legal_required));
            return;
        }
        if (!isProbablyValidBscAddress(walletAddress)) {
            walletLayout.setError(getString(R.string.invalid_wallet_address));
            showMessage(getString(R.string.invalid_wallet_address));
            return;
        }
        walletLayout.setError(null);
        if (!ApiClient.isConfigured()) {
            showMessage(getString(R.string.server_not_configured));
            return;
        }

        String backendIdentityType = expectedIdentityType;
        try {
            JSONObject payload = new JSONObject()
                    .put("name", fullName)
                    .put("email", mail)
                    .put("birth", date)
                    .put("addr", homeAddress)
                    // Server contract: each ISO alpha-2 code is submitted with its selected catalog name.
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
                    .put("termsVersion", termsDocumentVersion)
                    .put("privacyVersion", privacyDocumentVersion)
                    .put("termsLanguage", termsDocumentLanguage)
                    .put("privacyLanguage", privacyDocumentLanguage)
                    .put("clientVersion", BuildConfig.VERSION_NAME)
                    .put("pswd", pass)
                    .put("seed", recoverySeed)
                    .put("wallet_address", walletAddress);
            submit.setEnabled(false);
            submit.setText(R.string.submitting_registration);
            new Thread(() -> {
                JSONObject response;
                try {
                    response = ApiClient.post("/app/signup", payload);
                } catch (Exception error) {
                    response = new JSONObject();
                    try { response.put("msg", error.getMessage() == null ? "error" : error.getMessage()); }
                    catch (Exception ignored) { }
                }
                JSONObject finalResponse = response;
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    submit.setEnabled(true);
                    submit.setText(R.string.submit_registration);
                    if ("ok".equals(finalResponse.optString("msg"))) {
                        ((MainActivity) requireActivity()).showMessage(getString(R.string.signup_success));
                        dismissAllowingStateLoss();
                    } else if ("legal_documents_updated".equals(finalResponse.optString("auth"))) {
                        termsOpened = false;
                        privacyOpened = false;
                        termsDocumentVersion = "";
                        privacyDocumentVersion = "";
                        legalConsent.setChecked(false);
                        termsLink.setText(R.string.read_terms);
                        privacyLink.setText(R.string.read_privacy);
                        showMessage(getString(R.string.legal_documents_updated));
                    } else if ("identity_storage_unavailable".equals(finalResponse.optString("auth"))) {
                        showMessage(getString(R.string.identity_storage_unavailable));
                    } else {
                        ((MainActivity) requireActivity()).showApiError(finalResponse, true);
                    }
                });
            }).start();
        } catch (Exception error) {
            showMessage(getString(R.string.network_error));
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
        if (!isProbablyValidBscAddress(candidate)) {
            walletLayout.setError(getString(R.string.invalid_wallet_address));
            showMessage(getString(R.string.invalid_wallet_address));
            return;
        }
        wallet.setText(candidate);
        wallet.setSelection(candidate.length());
        walletLayout.setError(null);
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

    private void showMessage(String message) {
        View anchor = getView();
        if (anchor != null) Snackbar.make(anchor, message, Snackbar.LENGTH_LONG).show();
    }

    private static String value(TextView field) {
        return field.getText() == null ? "" : field.getText().toString().trim();
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) expandSheet((BottomSheetDialog) getDialog());
    }
}
