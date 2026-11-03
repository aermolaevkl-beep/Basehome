package com.example.basehome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shared normalization and token matching for user-entered search text. */
public final class SearchText {
    private SearchText() {}

    public static String normalize(String value) {
        if (value == null) return "";
        return value.replace('\u00A0', ' ')
                .toLowerCase(Locale.ROOT)
                .replace('\u0451', '\u0435')
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static boolean equalsNormalized(String first, String second) {
        return normalize(first).equals(normalize(second));
    }

    /** Every entered word/number must occur somewhere in the searchable text. */
    public static boolean matchesAllTokens(String searchableText, String query) {
        String normalizedQuery = normalize(query);
        if (normalizedQuery.isEmpty()) return true;

        String normalizedText = normalize(searchableText);
        if (normalizedText.isEmpty()) return false;

        String[] tokens = normalizedQuery.split("[^\\p{L}\\p{N}]+", 0);
        for (String token : tokens) {
            if (!token.isEmpty() && !normalizedText.contains(token)) return false;
        }
        return true;
    }

    /** Prefix spellings needed for case-sensitive Firebase orderByChild searches. */
    public static List<String> prefixVariants(String value) {
        String normalized = value == null ? "" : value.replace('\u00A0', ' ').trim();
        List<String> variants = new ArrayList<>();
        variants.add(normalized);
        for (int index = 0; index < normalized.length() && variants.size() < 32; index++) {
            char character = normalized.charAt(index);
            if (character != '\u0435' && character != '\u0415'
                    && character != '\u0451' && character != '\u0401') continue;
            int size = variants.size();
            for (int i = 0; i < size && variants.size() < 32; i++) {
                String variant = variants.get(i);
                char lower = Character.toLowerCase(character);
                char upper = Character.toUpperCase(character);
                char alternate = lower == '\u0435' ? '\u0451' : '\u0435';
                char alternateUpper = upper == '\u0415' ? '\u0401' : '\u0415';
                char replacement = Character.isUpperCase(character) ? alternateUpper : alternate;
                if (variant.charAt(index) != replacement) {
                    variants.add(variant.substring(0, index) + replacement + variant.substring(index + 1));
                }
            }
        }
        return variants;
    }
}
