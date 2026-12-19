package com.onex.app;

import android.graphics.Typeface;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.core.view.ViewCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Offline, localized Frequently Asked Questions with individually expandable answers. */
public final class FaqActivity extends AppCompatActivity {
    private LinearLayout faqContainer;
    private int surfaceColor;
    private int outlineColor;
    private int textColor;
    private int secondaryTextColor;
    private int primaryColor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_faq);

        faqContainer = findViewById(R.id.faqContainer);
        ImageButton backButton = findViewById(R.id.btnFaqBack);
        backButton.setOnClickListener(view -> finish());

        surfaceColor = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorSurface, Color.WHITE);
        outlineColor = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOutlineVariant, 0xFFE1E4E8);
        textColor = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurface, Color.BLACK);
        secondaryTextColor = MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF62666B);
        primaryColor = MaterialColors.getColor(this,
                androidx.appcompat.R.attr.colorPrimary, 0xFF3457D5);

        renderFaq();
    }

    private void renderFaq() {
        faqContainer.removeAllViews();
        try {
            JSONObject source = readFaqAsset();
            String language = "fr".equalsIgnoreCase(AppLocale.primaryLanguage(this))
                    ? "fr" : "en";
            JSONObject localized = source.optJSONObject(language);
            if (localized == null) localized = source.optJSONObject("en");
            JSONArray sections = localized == null ? null : localized.optJSONArray("sections");

            int renderedItems = 0;
            if (sections != null) {
                for (int sectionIndex = 0; sectionIndex < sections.length(); sectionIndex++) {
                    JSONObject section = sections.optJSONObject(sectionIndex);
                    if (section == null) continue;
                    String sectionTitle = section.optString("title", "").trim();
                    JSONArray items = section.optJSONArray("items");
                    if (items == null || items.length() == 0) continue;

                    if (!TextUtils.isEmpty(sectionTitle)) {
                        faqContainer.addView(createSectionTitle(sectionTitle));
                    }

                    for (int itemIndex = 0; itemIndex < items.length(); itemIndex++) {
                        JSONObject item = items.optJSONObject(itemIndex);
                        if (item == null) continue;
                        String question = item.optString("question", "").trim();
                        String answer = item.optString("answer", "").trim();
                        if (TextUtils.isEmpty(question) || TextUtils.isEmpty(answer)) continue;
                        faqContainer.addView(createQuestionCard(question, answer));
                        renderedItems++;
                    }
                }
            }

            if (renderedItems == 0) {
                faqContainer.addView(createStatusText(getString(R.string.faq_empty)));
            }
        } catch (IOException | JSONException exception) {
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Loading the offline FAQ asset", exception);
            faqContainer.addView(createStatusText(getString(R.string.faq_load_error)));
        }
        faqContainer.addView(createContactSection());
    }

    private View createContactSection() {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(16);
        cardParams.bottomMargin = dp(8);
        card.setLayoutParams(cardParams);
        card.setRadius(dp(16));
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(outlineColor);
        card.setCardBackgroundColor(surfaceColor);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(content, new MaterialCardView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText(R.string.faq_contact_section_title);
        title.setTextColor(textColor);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(title, true);
        content.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView message = new TextView(this);
        message.setText(R.string.faq_contact_section_message);
        message.setTextColor(secondaryTextColor);
        message.setTextSize(13);
        message.setLineSpacing(dp(3), 1.05f);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageParams.topMargin = dp(6);
        content.addView(message, messageParams);

        MaterialButton contactButton = new MaterialButton(this);
        contactButton.setText(R.string.faq_contact_button);
        contactButton.setIcon(ContextCompat.getDrawable(this, R.drawable.ic_contact));
        contactButton.setIconTint(ColorStateList.valueOf(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE)));
        contactButton.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        contactButton.setCornerRadius(dp(14));
        contactButton.setBackgroundTintList(ColorStateList.valueOf(primaryColor));
        contactButton.setTextColor(MaterialColors.getColor(this,
                com.google.android.material.R.attr.colorOnPrimary, Color.WHITE));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = dp(14);
        content.addView(contactButton, buttonParams);
        contactButton.setOnClickListener(view -> openContactForm());
        return card;
    }

    private void openContactForm() {
        Intent intent = new Intent(this, AccountActionActivity.class);
        intent.putExtra(AccountActionActivity.EXTRA_ACTION, AccountActionActivity.ACTION_CONTACT);
        DebugPreview.propagate(getIntent(), intent);
        startActivity(intent);
    }

    private JSONObject readFaqAsset() throws IOException, JSONException {
        StringBuilder content = new StringBuilder();
        try (InputStream input = getAssets().open("faq.json");
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                content.append(line).append('\n');
            }
        }
        return new JSONObject(content.toString());
    }

    private TextView createSectionTitle(String title) {
        TextView view = new TextView(this);
        view.setText(title);
        view.setTextColor(primaryColor);
        view.setTextSize(14);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(dp(2), dp(16), dp(2), dp(9));
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    private View createQuestionCard(String question, String answerText) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(9);
        card.setLayoutParams(cardParams);
        card.setRadius(dp(14));
        card.setCardElevation(0f);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(outlineColor);
        card.setCardBackgroundColor(surfaceColor);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(15), dp(13), dp(14), dp(13));
        card.addView(content, new MaterialCardView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView questionView = new TextView(this);
        questionView.setText(question);
        questionView.setTextColor(textColor);
        questionView.setTextSize(14.5f);
        questionView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        questionView.setGravity(Gravity.CENTER_VERTICAL);
        questionView.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams questionParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        questionParams.gravity = Gravity.CENTER_VERTICAL;
        header.addView(questionView, questionParams);

        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(ContextCompat.getDrawable(this, R.drawable.ic_expand_more));
        ImageViewCompat.setImageTintList(arrow, ColorStateList.valueOf(secondaryTextColor));
        LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(dp(24), dp(24));
        arrowParams.leftMargin = dp(10);
        header.addView(arrow, arrowParams);

        View divider = new View(this);
        divider.setBackgroundColor(outlineColor);
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dividerParams.topMargin = dp(12);
        dividerParams.bottomMargin = dp(10);
        content.addView(divider, dividerParams);
        divider.setVisibility(View.GONE);

        TextView answer = new TextView(this);
        answer.setText(answerText);
        answer.setTextColor(secondaryTextColor);
        answer.setTextSize(13.5f);
        answer.setLineSpacing(dp(4), 1.05f);
        answer.setTextIsSelectable(true);
        content.addView(answer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        answer.setVisibility(View.GONE);

        card.setContentDescription(getString(R.string.faq_expand_accessibility, question));
        card.setOnClickListener(view -> {
            boolean expanded = answer.getVisibility() != View.VISIBLE;
            TransitionManager.beginDelayedTransition(faqContainer, new AutoTransition());
            answer.setVisibility(expanded ? View.VISIBLE : View.GONE);
            divider.setVisibility(expanded ? View.VISIBLE : View.GONE);
            arrow.animate().rotation(expanded ? 180f : 0f).setDuration(160L).start();
            card.setContentDescription(getString(expanded
                    ? R.string.faq_collapse_accessibility
                    : R.string.faq_expand_accessibility, question));
        });

        return card;
    }

    private TextView createStatusText(String message) {
        TextView view = new TextView(this);
        view.setText(message);
        view.setTextColor(secondaryTextColor);
        view.setTextSize(14);
        view.setPadding(dp(4), dp(22), dp(4), dp(22));
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
