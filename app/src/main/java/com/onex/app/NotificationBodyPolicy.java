package com.onex.app;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Removes legacy navigation prompts from messages in the in-app notification inbox. */
final class NotificationBodyPolicy {
    private static final Pattern[] ENGLISH_NAVIGATION_SENTENCES = {
            Pattern.compile("\\b(?:open|launch|go\\s+to|navigate\\s+to|visit|access)\\b[\\s\\S]*\\b(?:onex|(?:the\\s+)?app|application|screen|page|section|area|market|seller)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(?:view|check|see|consult)\\b[\\s\\S]*\\b(?:in|inside|on)\\s+(?:the\\s+)?(?:onex\\s+)?app\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(?:tap|click|press)\\b", Pattern.CASE_INSENSITIVE),
    };
    private static final Pattern[] FRENCH_NAVIGATION_SENTENCES = {
            Pattern.compile("\\b(?:ouvrez?|ouvre|ouvrir|lancez?|allez|accédez|naviguez|visitez)\\b[\\s\\S]*\\b(?:onex|application|app|écran|page|rubrique|espace|marché|vendeur)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(?:consultez?|voir|affichez?)\\b[\\s\\S]*\\b(?:dans|sur)\\s+(?:l['’]application|l['’]app|onex)\\b", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\b(?:appuyez|cliquez)\\b", Pattern.CASE_INSENSITIVE),
    };

    private NotificationBodyPolicy() {
        throw new AssertionError("No instances");
    }

    static String clean(String value, boolean french) {
        return cleanText(value, french, french
                ? "Une nouvelle information concernant votre compte a été enregistrée."
                : "A new account update has been recorded.");
    }

    static String cleanTitle(String value, boolean french) {
        return cleanText(value, french, french
                ? "Information sur votre compte OneX"
                : "OneX Account Update");
    }

    private static String cleanText(String value, boolean french, String fallback) {
        String text = value == null ? "" : value.replace("\u0000", "")
                .replace('\r', ' ').replace('\n', ' ').trim();
        Pattern[] navigationPatterns = french
                ? FRENCH_NAVIGATION_SENTENCES : ENGLISH_NAVIGATION_SENTENCES;
        String[] sentences = text.split("(?<=[.!?;])\\s+");
        List<String> visibleSentences = new ArrayList<>(sentences.length);
        for (String sentence : sentences) {
            String candidate = sentence.trim();
            if (candidate.isEmpty()) continue;
            boolean navigationPrompt = false;
            for (Pattern pattern : navigationPatterns) {
                if (pattern.matcher(candidate).find()) {
                    navigationPrompt = true;
                    break;
                }
            }
            if (!navigationPrompt) visibleSentences.add(candidate);
        }
        String cleaned = String.join(" ", visibleSentences)
                .replaceAll("\\s+", " ")
                .replaceAll("\\s+([,;:.!?])", "$1").trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }
}
