package com.example.basehome;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GoogleAddress {

    private static final Pattern KW_PATTERN = Pattern.compile(
            "(?i)(.*?)\\s*,?\\s*\\b(?:кв(?:артира)?|кв-ра|к|комн|комната|пом|помещение|apt|apartment)\\.?\\s*(?:№|#)?\\s*[0-9]+[\\p{L}]?(?:[-/][0-9]+[\\p{L}]?)?"
    );
    private static final Pattern DASH_PATTERN = Pattern.compile(
            "(?i)^([^,;]*?\\b\\d+[\\p{L}]?(?:\\s*[/\\.]\\s*\\d+[\\p{L}]?)?(?:\\s*(?:корпус|корп|к)\\.?\\s*\\d+[\\p{L}]?)?(?:\\s*-[а-яА-Яa-zA-Z])?)\\s*-\\s*([0-9]+[\\p{L}]?)(?:\\b|[\\s,;].*)"
    );
    private static final Pattern APT_KW_PATTERN = Pattern.compile(
            "(?i)\\b(?:кв(?:артира)?|кв-ра|комн|комната|пом|помещение|apt|apartment)\\.?\\s*(?:№|#)?\\s*([0-9]+[\\p{L}]?(?:[-/][0-9]+[\\p{L}]?)?)"
    );
    private static final Pattern APT_DASH_PATTERN = Pattern.compile(
            "(?i)^[^,;]*?\\b\\d+[\\p{L}]?(?:\\s*[/\\.]\\s*\\d+[\\p{L}]?)?(?:\\s*(?:корпус|корп|к)\\.?\\s*\\d+[\\p{L}]?)?(?:\\s*-[а-яА-Яa-zA-Z])?\\s*-\\s*([0-9]+[\\p{L}]?)(?:\\b|[\\s,;].*)"
    );
    private static final Pattern APT_SLASH_PATTERN = Pattern.compile(
            "(?i)^[^,;]*?\\b\\d+[\\p{L}]?(?:\\s*[/\\.]\\s*\\d+[\\p{L}]?)?\\s*/\\s*([0-9]+[\\p{L}]?)(?:\\b|[\\s,;].*)"
    );
    private static final Pattern APT_COMMA_PATTERN = Pattern.compile(
            "(?i)^[^,;]*?\\b\\d+[\\p{L}]?\\s*,\\s*(?:кв\\.?\\s*)?([0-9]+[\\p{L}]?)(?:\\b|[\\s,;].*)"
    );
    private static final Pattern PREFIX_PATTERN = Pattern.compile(
            "(?i)\\b(?:г|гор|город|г-д|обл|область|р-н|район|пос|поселок|пгт|с|село|деревня|д|ул|улица|дом|корп|корпус|пер|переулок|пр-т|проспект|пр|бульвар|б-р|ш|шоссе|проезд|могилев|могилёв|минск|гомель|витебск|гродно|брест|бобруйск|барановичи|борисов|пинск|орша|мозырь|солигорск|новополоцк|лида)\\.?(?=\\W|$)"
    );
    private static final Pattern NON_ALPHANUM_PATTERN = Pattern.compile(
            "[^\\p{L}\\p{N}]"
    );
    private static final Pattern TRAILING_CLEAN_PATTERN = Pattern.compile(
            "[,;\\s-]+$"
    );
    private static final Pattern APT_PART_PATTERN = Pattern.compile(
            "(?i)^\\s*(?:кв(?:артира)?|кв-ра|apt|apartment)\\b.*|^\\s*№?\\s*кв\\.?\\s*.*"
    );
    private static final Pattern HOUSE_PART_PATTERN = Pattern.compile(
            "(?i)^\\s*(?:д(?:ом)?\\.?\\s*)?\\d+[\\p{L}]?(?:[-/ ]\\d+[\\p{L}]?)?\\s*$"
    );
    private static final Pattern DIGITS_PATTERN = Pattern.compile(
            ".*\\d+.*"
    );
    private static final Pattern TRAILING_HOUSE_NUMBER_PATTERN = Pattern.compile(
            "(?i)(?:^|[\\s,])(?:дом\\s*)?(\\d+[\\p{L}]?(?:[-/]\\d+[\\p{L}]?)?)\\s*$"
    );
    private static final Pattern TASK_STREET_HOUSE_PATTERN = Pattern.compile(
            "(?iu)^(.*?)(?:\\s+ул\\.?\\s*|\\s+улица\\s*|,\\s*|\\s+)(\\d+[\\p{L}]?(?:[-/]\\d+[\\p{L}]?)?)(?:\\s*,\\s*\\d+.*)?$"
    );
    private static final Pattern CLEAN_PREFIX_PAT = Pattern.compile(
            "(?i)\\b(?:г|гор|город|г-д|обл|область|р-н|район|пос|поселок|пгт|с|село|деревня|могилев|могилёв|минск|гомель|витебск|гродно|брест|бобруйск|барановичи|борисов|пинск|орша|мозырь|солигорск|новополоцк|лида)\\.?(?=\\W|$)"
    );
    private static final Pattern CLEAN_STREET_PAT = Pattern.compile(
            "(?i)\\b(?:ул|улица|д|дом|корп|корпус|пер|переулок|пр-т|проспект|пр|бульвар|б-р|ш|шоссе|проезд)\\.?(?=\\W|$)"
    );
    private static final Pattern APT_KW_PAT = Pattern.compile(
            "(?i)(.*?)\\b(?:кв(?:артира)?|кв-ра|к|комн|комната|пом|помещение|apt|apartment)\\.?\\s*(?:№|#)?\\s*([0-9]+[\\p{L}]?)"
    );
    private static final Pattern APT_DASH_PAT = Pattern.compile(
            "(?i)(.*?\\b\\d+[\\p{L}]?)\\s*-\\s*([0-9]+[\\p{L}]?)(?:\\b|\\s.*|$)"
    );
    private static final Pattern APT_COMMA_PAT = Pattern.compile(
            "(?i)(.*?\\b\\d+[\\p{L}]?)\\s*,\\s*(?:кв\\.?\\s*)?([0-9]+[\\p{L}]?)(?:\\b|\\s.*|$)"
    );
    private static final Pattern APT_SLASH_PAT = Pattern.compile(
            "(?i)(.*?\\b\\d+[\\p{L}]?)\\s*/\\s*([0-9]+[\\p{L}]?)(?:\\b|\\s.*|$)"
    );

    public static String parseFullAddressKey(String rawText) {
        if (rawText == null) return "";
        String s = SearchText.normalize(rawText);
        if (s.isEmpty()) return "";

        s = CLEAN_PREFIX_PAT.matcher(s).replaceAll(" ");
        s = CLEAN_STREET_PAT.matcher(s).replaceAll(" ");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) return "";

        String houseStr = s;
        String aptStr = "";

        Matcher kw = APT_KW_PAT.matcher(s);
        if (kw.find()) {
            houseStr = kw.group(1);
            aptStr = kw.group(2);
        } else {
            Matcher dash = APT_DASH_PAT.matcher(s);
            if (dash.find()) {
                houseStr = dash.group(1);
                aptStr = dash.group(2);
            } else {
                Matcher comma = APT_COMMA_PAT.matcher(s);
                if (comma.find()) {
                    houseStr = comma.group(1);
                    aptStr = comma.group(2);
                } else {
                    Matcher slash = APT_SLASH_PAT.matcher(s);
                    if (slash.find()) {
                        houseStr = slash.group(1);
                        aptStr = slash.group(2);
                    }
                }
            }
        }

        String houseKey = houseStr != null ? houseStr.replaceAll("[^\\p{L}\\p{N}]", "") : "";
        String aptKey = aptStr != null ? aptStr.replaceAll("[^\\p{L}\\p{N}]", "") : "";

        if (houseKey.isEmpty()) return "";
        if (aptKey.isEmpty()) return houseKey;
        return houseKey + "_apt_" + aptKey;
    }

    public static String parseHouseKey(String rawText) {
        String fullKey = parseFullAddressKey(rawText);
        if (fullKey.contains("_apt_")) {
            return fullKey.substring(0, fullKey.indexOf("_apt_"));
        }
        return fullKey;
    }

    /** Builds a stable street-and-house key without interpreting house-number slashes as apartments. */
    public static String parseStreetHouseKey(String street, String house) {
        String streetName = canonicalStreetName(street);
        String houseNumber = normalizeHouseNumber(house);
        if (streetName.isEmpty() || houseNumber.isEmpty()) return "";
        return compact(streetName) + houseNumber;
    }

    /** Alternate street keys are used only for matching named streets to surname-only records. */
    public static java.util.Set<String> parseStreetHouseMatchKeys(String street, String house) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        String exactKey = parseStreetHouseKey(street, house);
        if (exactKey.isEmpty()) return keys;
        keys.add(exactKey);
        String[] words = canonicalStreetName(street).split("\\s+");
        String normalizedHouse = normalizeHouseNumber(house);
        for (String word : words) {
            String normalizedWord = compact(word);
            if (normalizedWord.length() >= 3 && !normalizedWord.matches("\\d+")) {
                keys.add(normalizedWord + normalizedHouse);
            }
        }
        return keys;
    }

    /** Builds the stable key from a task address, excluding any apartment number. */
    public static String parseStreetHouseKey(String rawAddress) {
        String[] parts = parseStreetAndHouse(rawAddress);
        return parts == null ? "" : parseStreetHouseKey(parts[0], parts[1]);
    }

    public static java.util.Set<String> parseStreetHouseMatchKeys(String rawAddress) {
        String[] parts = parseStreetAndHouse(rawAddress);
        return parts == null ? java.util.Collections.emptySet()
                : parseStreetHouseMatchKeys(parts[0], parts[1]);
    }

    private static String[] parseStreetAndHouse(String rawAddress) {
        if (rawAddress == null || rawAddress.trim().isEmpty()) return null;
        Matcher taskMatcher = TASK_STREET_HOUSE_PATTERN.matcher(SearchText.normalize(rawAddress));
        if (taskMatcher.find()) {
            String taskStreet = taskMatcher.group(1);
            String taskHouse = taskMatcher.group(2);
            if (taskStreet != null && taskHouse != null) {
                taskStreet = taskStreet.trim();
                taskHouse = taskHouse.trim();
                if (!canonicalStreetName(taskStreet).isEmpty()) return new String[]{taskStreet, taskHouse};
            }
        }
        String streetHouse = new GoogleAddress(rawAddress).getStreetHouse();
        Matcher matcher = TRAILING_HOUSE_NUMBER_PATTERN.matcher(SearchText.normalize(streetHouse));
        if (!matcher.find() || matcher.group(1) == null) return null;
        String street = streetHouse.substring(0, matcher.start()).trim();
        String house = matcher.group(1);
        return street.isEmpty() || house.isEmpty() ? null : new String[]{street, house};
    }

    private static String normalizeHouseNumber(String house) {
        return NON_ALPHANUM_PATTERN.matcher(SearchText.normalize(house)).replaceAll("");
    }

    private static String compact(String value) {
        return NON_ALPHANUM_PATTERN.matcher(SearchText.normalize(value)).replaceAll("");
    }

    private static String canonicalStreetName(String street) {
        String value = SearchText.normalize(street).replaceAll("[.,;]", " ");
        value = PREFIX_PATTERN.matcher(value).replaceAll(" ");
        value = stripStreetNumberingWords(value);
        return value.replaceAll("\\s+", " ").trim();
    }

    private static String stripStreetNumberingWords(String street) {
        return street.replaceAll("(?i)\\b(?:улица|ул|проспект|пр-т|переулок|пер|бульвар|б-р|шоссе|ш|проезд)\\.?(?=\\W|$)", " ")
                .replaceAll("\\s+", " ").trim();
    }

    @SerializedName("street")
    private String street;

    private transient String cachedStreetHouse;
    private transient String cachedStreetHouseKey;
    private transient String cachedApartment;

    public GoogleAddress() {}

    private java.util.ArrayList<String> visits;

    public GoogleAddress(String street) {
        this.street = street;
    }

    public GoogleAddress(String street, java.util.ArrayList<String> visits) {
        this.street = street;
        this.visits = visits;
    }

    public GoogleAddress(String street, String streetHouse, String streetHouseKey, String apartment, java.util.ArrayList<String> visits) {
        this.street = street;
        this.cachedStreetHouse = streetHouse;
        this.cachedStreetHouseKey = streetHouseKey;
        this.cachedApartment = apartment;
        this.visits = visits;
    }

    public java.util.ArrayList<String> getVisits() {
        return visits == null ? new java.util.ArrayList<>() : visits;
    }

    public String getStreet() {
        return street != null ? street : "";
    }

    public void setStreet(String street) {
        this.street = street;
    }

    /** Returns the leading street + house portion, excluding an apartment number. */
    public String getStreetHouse() {
        if (cachedStreetHouse != null) return cachedStreetHouse;

        String normalized = getStreet().replace('\u00A0', ' ').trim();
        if (normalized.isEmpty()) {
            cachedStreetHouse = "";
            return "";
        }

        // 1. Поиск явных ключевых слов квартиры (кв, квартира, кв-ра, apt)
        Matcher kwMatcher = KW_PATTERN.matcher(normalized);
        if (kwMatcher.find()) {
            String candidate = kwMatcher.group(1);
            if (candidate != null && !candidate.trim().isEmpty()) {
                cachedStreetHouse = cleanAddressString(candidate);
                return cachedStreetHouse;
            }
        }

        // 2. Поиск формата улица дом-квартира (например "кулешова 22-14" или "ул. Кулешова, 22-14")
        Matcher dashMatcher = DASH_PATTERN.matcher(normalized);
        if (dashMatcher.find()) {
            String candidate = dashMatcher.group(1);
            if (candidate != null && !candidate.trim().isEmpty()) {
                cachedStreetHouse = cleanAddressString(candidate);
                return cachedStreetHouse;
            }
        }

        // 3. Резервный разбор по запятым
        String[] parts = normalized.split(",");
        StringBuilder address = new StringBuilder();
        for (String rawPart : parts) {
            String part = rawPart.trim();
            if (part.isEmpty() || isApartmentPart(part)) break;
            if (address.length() > 0 && containsHouseNumber(address.toString()) && isHousePart(part)) break;
            if (address.length() > 0 && !isHousePart(part)) break;
            if (address.length() > 0) address.append(", ");
            address.append(part);
            if (containsHouseNumber(address.toString())) break;
        }

        String result = address.length() == 0 ? parts[0].trim() : address.toString();
        result = result.replaceAll("(?i)\\b(?:кв(?:артира)?|кв-ра|apt|apartment)\\.?\\s*#?\\s*[^,;]*", "").trim();
        cachedStreetHouse = cleanAddressString(result);
        return cachedStreetHouse;
    }

    private static String cleanAddressString(String input) {
        if (input == null) return "";
        String result = input.trim();
        return TRAILING_CLEAN_PATTERN.matcher(result).replaceAll("").trim();
    }

    public String getStreetHouseKey() {
        if (cachedStreetHouseKey != null) {
            cachedStreetHouseKey = SearchText.normalize(cachedStreetHouseKey);
            return cachedStreetHouseKey;
        }

        String streetHouse = SearchText.normalize(getStreetHouse());
        streetHouse = PREFIX_PATTERN.matcher(streetHouse).replaceAll("");
        cachedStreetHouseKey = NON_ALPHANUM_PATTERN.matcher(streetHouse).replaceAll("");
        return cachedStreetHouseKey;
    }

    public static String getFullAddressKey(String streetHouseKey, String apartment) {
        String normalizedStreetHouseKey = SearchText.normalize(streetHouseKey);
        if (normalizedStreetHouseKey.isEmpty()) return "";
        if (apartment == null || apartment.trim().isEmpty()) return normalizedStreetHouseKey;
        String cleanApt = SearchText.normalize(apartment).replaceAll("[^\\p{L}\\p{N}]", "");
        if (cleanApt.isEmpty()) return normalizedStreetHouseKey;
        return normalizedStreetHouseKey + "_apt_" + cleanApt;
    }

    public String getFullAddressKey() {
        return getFullAddressKey(getStreetHouseKey(), getApartment());
    }

    /** Returns the apartment number when present in the source row. */
    public String getApartment() {
        if (cachedApartment != null) return cachedApartment;

        String normalized = getStreet().replace('\u00A0', ' ').trim();
        if (normalized.isEmpty()) {
            cachedApartment = "";
            return "";
        }

        // 1. Поиск явных ключевых слов квартиры (кв, квартира)
        Matcher kwMatcher = APT_KW_PATTERN.matcher(normalized);
        if (kwMatcher.find()) {
            String apt = kwMatcher.group(1);
            cachedApartment = apt != null ? apt.trim() : "";
            return cachedApartment;
        }

        // 2. Поиск формата дом-квартира ("кулешова 22-14")
        Matcher dashMatcher = APT_DASH_PATTERN.matcher(normalized);
        if (dashMatcher.find()) {
            String apt = dashMatcher.group(1);
            cachedApartment = apt != null ? apt.trim() : "";
            return cachedApartment;
        }

        // 3. Поиск формата с косой чертой ("кулешова 22/14")
        Matcher slashMatcher = APT_SLASH_PATTERN.matcher(normalized);
        if (slashMatcher.find()) {
            String apt = slashMatcher.group(1);
            cachedApartment = apt != null ? apt.trim() : "";
            return cachedApartment;
        }

        // 4. Поиск формата через запятую ("кулешова 22, 14")
        Matcher commaMatcher = APT_COMMA_PATTERN.matcher(normalized);
        if (commaMatcher.find()) {
            String apt = commaMatcher.group(1);
            cachedApartment = apt != null ? apt.trim() : "";
            return cachedApartment;
        }

        cachedApartment = "";
        return "";
    }

    /** Pre-filters rows coming from Google Sheets to exclude empty, header or non-address rows. */
    public static boolean isValidAddressRow(String row) {
        if (row == null) return false;
        String trimmed = row.replace('\u00A0', ' ').trim();
        if (trimmed.length() < 3) return false;

        String lower = SearchText.normalize(trimmed);
        if (lower.equals("адрес") || lower.equals("улица") || lower.equals("фио")
                || lower.startsWith("адрес,") || lower.startsWith("улица,")
                || lower.startsWith("список") || lower.startsWith("№ п/п")
                || lower.startsWith("дата выезда") || lower.startsWith("таблица")) {
            return false;
        }

        GoogleAddress ga = new GoogleAddress(trimmed);
        String streetHouse = ga.getStreetHouse();
        if (streetHouse.isEmpty()) return false;

        return containsHouseNumber(streetHouse);
    }

    public int getApartmentCount() {
        java.util.Set<String> apartments = new java.util.LinkedHashSet<>();
        for (String visit : getVisits()) {
            String apartment = new GoogleAddress(visit).getApartment();
            if (!apartment.isEmpty()) apartments.add(apartment.toLowerCase(java.util.Locale.ROOT));
        }
        return apartments.size();
    }

    private static boolean isApartmentPart(String value) {
        return APT_PART_PATTERN.matcher(value).matches();
    }

    private static boolean isHousePart(String value) {
        return HOUSE_PART_PATTERN.matcher(value).matches();
    }

    private static boolean containsHouseNumber(String value) {
        return DIGITS_PATTERN.matcher(value).matches();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        GoogleAddress that = (GoogleAddress) o;
        return Objects.equals(street, that.street);
    }

    @Override
    public int hashCode() {
        return Objects.hash(street);
    }
}
