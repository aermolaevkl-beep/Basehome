package com.example.basehome;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class GoogleDatabaseActivity extends AppCompatActivity {

    private EditText etSearch;
    private LinearLayout llLoadingContainer;
    private TextView tvLoadingMessage;
    private TextView tvDatabaseEmptyState;
    private GoogleAddressAdapter adapter;
    
    private static volatile List<GoogleAddress> cachedGroupedAddresses = null;
    private static volatile String cachedGroupedAddressesCity = null;
    
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final AtomicInteger parsedAddressCount = new AtomicInteger();
    private final AtomicInteger skippedAddressCount = new AtomicInteger();
    private final AtomicInteger apartmentCount = new AtomicInteger();
    private final AtomicInteger missingAddressCount = new AtomicInteger();
    private final Runnable progressUpdater = new Runnable() {
        @Override
        public void run() {
            if (llLoadingContainer != null
                    && llLoadingContainer.getVisibility() == View.VISIBLE) {
                tvLoadingMessage.setText("Получено адресов: " + parsedAddressCount.get());
                mainHandler.postDelayed(this, 150);
            }
        }
    };
    private Future<?> searchTask;
    private AppDatabase db;
    private String targetCity = "Могилев";
    private boolean isAdmin;
    private List<String> updateCities = new ArrayList<>();
    private int currentCityIndex;
    private int totalSourceRows;
    private int totalSavedRows;
    private int totalSkippedRows;
    private int totalMissingRows;
    private int totalApartmentRows;
    private long totalParseDurationMs;
    private long totalSaveDurationMs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_google_database);
        SwipeBackHelper.attach(this);

        db = AppDatabase.getInstance(this);
        String extraCity = getIntent().getStringExtra("city");
        if (extraCity != null && !extraCity.trim().isEmpty() && !CityManager.ALL_CITIES.equalsIgnoreCase(extraCity)) {
            targetCity = extraCity.trim();
        }

        etSearch = findViewById(R.id.etSearchDatabase);
        llLoadingContainer = findViewById(R.id.llLoadingContainer);
        tvLoadingMessage = findViewById(R.id.tvLoadingMessage);
        tvDatabaseEmptyState = findViewById(R.id.tvDatabaseEmptyState);
        RecyclerView rvResults = findViewById(R.id.rvDatabaseResults);
        ImageButton btnBack = findViewById(R.id.btnBackDatabase);
        ImageButton btnUpdate = findViewById(R.id.btnUpdateDatabase);

        rvResults.setLayoutManager(new LinearLayoutManager(this));
        adapter = new GoogleAddressAdapter(new ArrayList<>(), true, this::showAddressVisits);
        rvResults.setAdapter(adapter);

        btnBack.setOnClickListener(v -> finish());
        btnUpdate.setOnClickListener(v -> {
            if (isAdmin) {
                new AlertDialog.Builder(this)
                        .setTitle("Обновление всех городов")
                        .setMessage("Загрузить базы задач для всех городов из Firebase?")
                        .setPositiveButton("Да", (d, w) -> loadAllCitiesFromNetwork())
                        .setNegativeButton("Отмена", null)
                        .show();
            } else {
                new AlertDialog.Builder(this)
                        .setTitle("Обновление")
                        .setMessage("Загрузить свежую базу для г. " + targetCity + " из Firebase?")
                        .setPositiveButton("Да", (d, w) -> loadDataFromNetwork())
                        .setNegativeButton("Отмена", null)
                        .show();
            }
        });
        loadAdminStatus();
        etSearch.post(() -> performSimpleSearch(etSearch.getText().toString()));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                mainHandler.removeCallbacksAndMessages(null);
                mainHandler.postDelayed(() -> performSimpleSearch(s.toString()), 300);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void loadAdminStatus() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;
        FirebaseDatabase.getInstance().getReference("users").child(uid).child("isAdmin").get()
                .addOnSuccessListener(snapshot -> {
                    isAdmin = Boolean.TRUE.equals(snapshot.getValue(Boolean.class));
                    if (isAdmin) {
                        ImageButton updateButton = findViewById(R.id.btnUpdateDatabase);
                        updateButton.setContentDescription("Обновить базы всех городов");
                    }
                    loadInitialData();
                })
                .addOnFailureListener(error -> {
                    isAdmin = false;
                    loadInitialData();
                });
    }

    private void loadInitialData() {
        String expectedCacheCity = isAdmin ? "__ALL_CITIES__" : targetCity;
        if (cachedGroupedAddresses != null && expectedCacheCity.equalsIgnoreCase(cachedGroupedAddressesCity)) {
            llLoadingContainer.setVisibility(View.GONE);
            etSearch.setEnabled(true);
            performSimpleSearch(etSearch.getText().toString());
        } else {
            tvDatabaseEmptyState.setText(R.string.database_loading_local);
            tvDatabaseEmptyState.setVisibility(View.VISIBLE);
            loadFromLocalDb();
        }
    }

    private void loadFromLocalDb() {
        llLoadingContainer.setVisibility(View.VISIBLE);
        tvLoadingMessage.setText("Чтение локальной базы...");
        etSearch.setEnabled(false);

        executor.execute(() -> {
            List<GoogleAddressEntity> entities;
            if (isAdmin) {
                entities = db.googleAddressDao().getAllEntities();
            } else {
                entities = db.googleAddressDao().getEntitiesForCity(targetCity);
            }
            if (entities != null && !entities.isEmpty()) {
                List<GoogleAddressEntity> validEntities = new ArrayList<>(entities.size());
                for (GoogleAddressEntity entity : entities) {
                    String fullText = entity.getFullText();
                    String key = entity.getStreetHouseKey();
                    String house = entity.getStreetHouse();
                    if (key.isEmpty() || house.isEmpty()) {
                        GoogleAddress ga = new GoogleAddress(fullText);
                        house = ga.getStreetHouse();
                        key = ga.getStreetHouseKey();
                        if (!house.isEmpty() && !key.isEmpty()) {
                            entity.setStreetHouse(house);
                            entity.setStreetHouseKey(key);
                            entity.setApartment(ga.getApartment());
                        }
                    }
                    if (!key.isEmpty()) {
                        validEntities.add(entity);
                    }
                }
                cachedGroupedAddresses = groupAddressesFromEntities(validEntities);
                cachedGroupedAddressesCity = isAdmin ? "__ALL_CITIES__" : targetCity;
                runOnUiThread(() -> {
                    llLoadingContainer.setVisibility(View.GONE);
                    etSearch.setEnabled(true);
                    performSimpleSearch(etSearch.getText().toString());
                });
            } else {
                runOnUiThread(this::loadDataFromNetwork);
            }
        });
    }

    private void loadDataFromNetwork() {
        beginLoading();
        parsedAddressCount.set(0);
        skippedAddressCount.set(0);
        apartmentCount.set(0);
        missingAddressCount.set(0);
        fetchCityFromNetwork(targetCity, false);
    }

    private void beginLoading() {
        llLoadingContainer.setVisibility(View.VISIBLE);
        tvLoadingMessage.setText("Получено адресов: 0");
        mainHandler.removeCallbacks(progressUpdater);
        mainHandler.postDelayed(progressUpdater, 150);
        etSearch.setEnabled(false);
    }

    private void loadAllCitiesFromNetwork() {
        beginLoading();
        updateCities = new ArrayList<>();
        currentCityIndex = 0;
        totalSourceRows = totalSavedRows = totalSkippedRows = totalMissingRows = totalApartmentRows = 0;
        totalParseDurationMs = totalSaveDurationMs = 0L;
        CityManager.loadCitiesFromFirebase(cities -> {
            for (String city : cities) {
                if (city != null && !city.trim().isEmpty()
                        && !CityManager.ALL_CITIES.equalsIgnoreCase(city)
                        && !updateCities.contains(city.trim())) {
                    updateCities.add(city.trim());
                }
            }
            if (updateCities.isEmpty()) {
                showError("Список городов пуст. Базы не обновлены.");
                return;
            }
            loadNextCity();
        });
    }

    private void loadNextCity() {
        if (currentCityIndex >= updateCities.size()) {
            finishAllCitiesUpdate();
            return;
        }
        String city = updateCities.get(currentCityIndex);
        tvLoadingMessage.setText("Обновление города " + (currentCityIndex + 1) + "/"
                + updateCities.size() + ": " + city);
        fetchCityFromNetwork(city, true);
    }

    private void fetchCityFromNetwork(String city, boolean allCitiesUpdate) {
        FirebaseDatabase.getInstance().getReference("database").child(getFirebaseCityKey(city)).get()
                .addOnSuccessListener(snapshot -> executor.execute(() -> {
                    long parseStartMs = android.os.SystemClock.elapsedRealtime();
                    int sourceRows = (int) snapshot.getChildrenCount();
                    int skippedRows = 0;
                    int missingRows = 0;
                    int apartments = 0;
                    List<GoogleAddressEntity> entities = new ArrayList<>(sourceRows);
                    for (DataSnapshot rowSnapshot : snapshot.getChildren()) {
                        String address = getChildText(rowSnapshot, "address");
                        if (address.isEmpty()) {
                            missingRows++;
                            continue;
                        }
                        String date = getChildText(rowSnapshot, "date");
                        String installer = getChildText(rowSnapshot, "installer");
                        String workType = getChildText(rowSnapshot, "work_type");
                        String account = getChildText(rowSnapshot, "account");
                        String apartment = getChildText(rowSnapshot, "apartment");
                        String addressWithApartment = address;
                        if (!apartment.isEmpty() && new GoogleAddress(address).getApartment().isEmpty()) {
                            addressWithApartment = address + ", кв. " + apartment;
                        }
                        String fullText = joinNonEmpty(addressWithApartment, date, installer, workType, account);
                        GoogleAddress parsedAddress = new GoogleAddress(addressWithApartment);
                        String house = parsedAddress.getStreetHouse();
                        String key = SearchText.normalize(parsedAddress.getStreetHouseKey());
                        String parsedApartment = parsedAddress.getApartment();
                        if (house.isEmpty() || key.isEmpty()) {
                            skippedRows++;
                            continue;
                        }
                        entities.add(new GoogleAddressEntity(city, fullText, house, key,
                                parsedApartment.isEmpty() ? apartment : parsedApartment));
                        if (!parsedApartment.isEmpty() || !apartment.isEmpty()) apartments++;
                        parsedAddressCount.incrementAndGet();
                    }
                    long parseMs = android.os.SystemClock.elapsedRealtime() - parseStartMs;
                    mainHandler.post(() -> tvLoadingMessage.setText("Сохранение базы города " + city + "..."));
                    long saveStartMs = android.os.SystemClock.elapsedRealtime();
                    db.runInTransaction(() -> {
                        db.googleAddressDao().deleteForCity(city);
                        db.googleAddressDao().insertAll(entities);
                    });
                    long saveMs = android.os.SystemClock.elapsedRealtime() - saveStartMs;
                    int savedCount = db.googleAddressDao().getCountForCity(city);
                    TasksActivity.clearAddressMemoryCache();
                    List<GoogleAddress> grouped = groupAddressesFromEntities(entities);
                    final int finalSourceRows = sourceRows;
                    final int finalSkippedRows = skippedRows;
                    final int finalMissingRows = missingRows;
                    final int finalApartments = apartments;
                    final long finalParseMs = parseMs;
                    final long finalSaveMs = saveMs;
                    mainHandler.post(() -> {
                        if (SearchText.equalsNormalized(city, targetCity)) {
                            cachedGroupedAddresses = grouped;
                            cachedGroupedAddressesCity = city;
                        }
                        if (allCitiesUpdate) {
                            totalSourceRows += finalSourceRows;
                            totalSavedRows += savedCount;
                            totalSkippedRows += finalSkippedRows;
                            totalMissingRows += finalMissingRows;
                            totalApartmentRows += finalApartments;
                            totalParseDurationMs += finalParseMs;
                            totalSaveDurationMs += finalSaveMs;
                            currentCityIndex++;
                            loadNextCity();
                        } else {
                            showSingleCityReport(city, finalSourceRows, savedCount, finalSkippedRows,
                                    finalMissingRows, finalApartments, finalParseMs, finalSaveMs, grouped);
                        }
                    });
                }))
                .addOnFailureListener(error -> showError("Не удалось загрузить базу города " + city + ": "
                        + error.getLocalizedMessage()))
                .addOnCanceledListener(() -> showError("Загрузка базы города " + city + " отменена"));
    }

    private void showSingleCityReport(String city, int sourceRows, int savedCount, int skippedRows,
                                     int missingRows, int apartments, long parseMs, long saveMs,
                                     List<GoogleAddress> grouped) {
        mainHandler.removeCallbacks(progressUpdater);
        llLoadingContainer.setVisibility(View.GONE);
        etSearch.setEnabled(true);
        cachedGroupedAddresses = grouped;
        cachedGroupedAddressesCity = city;
        performSimpleSearch(etSearch.getText().toString());
        new AlertDialog.Builder(this).setTitle("Отчёт обновления базы")
                .setMessage("Город: " + city + "\nСтрок в Firebase: " + sourceRows
                        + "\nАдресов сохранено: " + savedCount
                        + "\nИз них с квартирой: " + apartments
                        + "\nПропущено — не удалось разобрать адрес: " + skippedRows
                        + "\nПропущено — пустое поле address: " + missingRows
                        + "\nРазбор: " + parseMs + " мс\nСохранение: " + saveMs + " мс")
                .setPositiveButton("ОК", null).show();
    }

    private void finishAllCitiesUpdate() {
        executor.execute(() -> {
            List<GoogleAddressEntity> entities = isAdmin
                    ? db.googleAddressDao().getAllEntities()
                    : db.googleAddressDao().getEntitiesForCity(targetCity);
            List<GoogleAddress> grouped = groupAddressesFromEntities(entities);
            mainHandler.post(() -> {
                cachedGroupedAddresses = grouped;
                cachedGroupedAddressesCity = isAdmin ? "__ALL_CITIES__" : targetCity;
                mainHandler.removeCallbacks(progressUpdater);
                llLoadingContainer.setVisibility(View.GONE);
                etSearch.setEnabled(true);
                performSimpleSearch(etSearch.getText().toString());
                new AlertDialog.Builder(this).setTitle("Обновление всех городов завершено")
                        .setMessage("Городов обновлено: " + updateCities.size()
                                + "\nСтрок в Firebase: " + totalSourceRows
                                + "\nАдресов сохранено: " + totalSavedRows
                                + "\nИз них с квартирой: " + totalApartmentRows
                                + "\nПропущено — не удалось разобрать адрес: " + totalSkippedRows
                                + "\nПропущено — пустое поле address: " + totalMissingRows
                                + "\nРазбор: " + totalParseDurationMs + " мс"
                                + "\nСохранение: " + totalSaveDurationMs + " мс")
                        .setPositiveButton("ОК", null).show();
            });
        });
    }

    private String getFirebaseCityKey(String city) {
        String normalized = city == null ? "" : city.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("могилев") || normalized.equals("могилёв")) return "mogilev";
        if (normalized.equals("бобруйск")) return "bobruisk";
        if (normalized.equals("горки")) return "gorki";
        if (normalized.equals("орша")) return "orsha";

        StringBuilder sb = new StringBuilder();
        for (char c : normalized.replace('ё', 'е').toCharArray()) {
            switch (c) {
                case 'а': sb.append("a"); break;
                case 'б': sb.append("b"); break;
                case 'в': sb.append("v"); break;
                case 'г': sb.append("g"); break;
                case 'д': sb.append("d"); break;
                case 'е': case 'э': sb.append("e"); break;
                case 'ж': sb.append("zh"); break;
                case 'з': sb.append("z"); break;
                case 'и': case 'й': sb.append("i"); break;
                case 'к': sb.append("k"); break;
                case 'л': sb.append("l"); break;
                case 'м': sb.append("m"); break;
                case 'н': sb.append("n"); break;
                case 'о': sb.append("o"); break;
                case 'п': sb.append("p"); break;
                case 'р': sb.append("r"); break;
                case 'с': sb.append("s"); break;
                case 'т': sb.append("t"); break;
                case 'у': sb.append("u"); break;
                case 'ф': sb.append("f"); break;
                case 'х': sb.append("kh"); break;
                case 'ц': sb.append("ts"); break;
                case 'ч': sb.append("ch"); break;
                case 'ш': sb.append("sh"); break;
                case 'щ': sb.append("shch"); break;
                case 'ы': sb.append("y"); break;
                case 'ю': sb.append("yu"); break;
                case 'я': sb.append("ya"); break;
                case 'ь': case 'ъ': break;
                default:
                    if (Character.isLetterOrDigit(c)) {
                        sb.append(c);
                    } else {
                        sb.append("_");
                    }
                    break;
            }
        }
        return sb.toString().replaceAll("_+", "_").replaceAll("^_+|_+$", "");
    }

    private String getChildText(DataSnapshot snapshot, String childName) {
        Object value = snapshot.child(childName).getValue();
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String joinNonEmpty(String... values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) continue;
            if (result.length() > 0) result.append(", ");
            result.append(value.trim().replace('\u00A0', ' '));
        }
        return result.toString();
    }

    private void showAddressVisits(GoogleAddress address) {
        Intent intent = new Intent(this, GoogleAddressDetailActivity.class);
        intent.putExtra(GoogleAddressDetailActivity.EXTRA_ADDRESS, address.getStreetHouse());
        intent.putStringArrayListExtra(GoogleAddressDetailActivity.EXTRA_VISITS, address.getVisits());
        startActivity(intent);
    }

    private List<GoogleAddress> groupAddressesFromEntities(List<GoogleAddressEntity> entities) {
        java.util.LinkedHashMap<String, GoogleAddress> grouped = new java.util.LinkedHashMap<>();
        for (GoogleAddressEntity entity : entities) {
            if (Thread.currentThread().isInterrupted()) return new ArrayList<>();
            String addressKey = SearchText.normalize(entity.getStreetHouseKey());
            if (addressKey.isEmpty()) continue;

            GoogleAddress address = grouped.get(addressKey);
            if (address == null) {
                address = new GoogleAddress(entity.getFullText(), entity.getStreetHouse(),
                        entity.getStreetHouseKey(), entity.getApartment(), new ArrayList<>());
                grouped.put(addressKey, address);
            }
            address.getVisits().add(entity.getFullText());
        }
        return new ArrayList<>(grouped.values());
    }

    private void performSimpleSearch(String query) {
        if (searchTask != null) searchTask.cancel(true);
        List<GoogleAddress> source = cachedGroupedAddresses;
        if (source == null) {
            adapter.updateList(new ArrayList<>());
            tvDatabaseEmptyState.setText(R.string.database_loading_local);
            tvDatabaseEmptyState.setVisibility(View.VISIBLE);
            return;
        }

        final String input = SearchText.normalize(query);
        if (source.isEmpty()) {
            adapter.updateList(new ArrayList<>());
            tvDatabaseEmptyState.setText(R.string.database_empty);
            tvDatabaseEmptyState.setVisibility(View.VISIBLE);
            return;
        }
        if (input.isEmpty()) {
            adapter.updateList(new ArrayList<>());
            tvDatabaseEmptyState.setText(R.string.database_search_prompt);
            tvDatabaseEmptyState.setVisibility(View.VISIBLE);
            return;
        }
        tvDatabaseEmptyState.setVisibility(View.GONE);
        searchTask = executor.submit(() -> {
            List<GoogleAddress> result = new ArrayList<>();
            String[] words = input.split("[^\\p{L}\\p{N}-]+");
            for (GoogleAddress address : source) {
                if (Thread.currentThread().isInterrupted()) return;
                String searchArea = SearchText.normalize(address.getStreetHouse());
                boolean match = true;

                for (String word : words) {
                    if (word.isEmpty()) continue;

                    if (word.contains("-")) {
                        String[] parts = word.split("-");
                        for (String part : parts) {
                            if (part.matches("\\d+")) {
                                if (!containsWholeHouseNumber(searchArea, part)
                                        && !containsVisitNumber(address.getVisits(), part)) {
                                    match = false;
                                    break;
                                }
                            } else if (!SearchText.matchesAllTokens(searchArea, part)) {
                                match = false;
                                break;
                            }
                        }
                    } else if (word.matches("\\d+")) {
                        if (!containsWholeHouseNumber(searchArea, word)) {
                            match = false;
                            break;
                        }
                    } else if (!SearchText.matchesAllTokens(searchArea, word)) {
                        match = false;
                        break;
                    }
                }
                if (match) result.add(address);
            }

            result.sort((a1, a2) -> compareHouses(a1.getStreetHouse(), a2.getStreetHouse()));
            mainHandler.post(() -> {
                adapter.updateList(result);
                if (!result.isEmpty()) {
                    tvDatabaseEmptyState.setVisibility(View.GONE);
                } else {
                    tvDatabaseEmptyState.setText(R.string.database_no_results);
                    tvDatabaseEmptyState.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private static int compareHouses(String h1, String h2) {
        String street1 = h1.replaceAll("\\d+.*", "").trim();
        String street2 = h2.replaceAll("\\d+.*", "").trim();
        int streetComp = street1.compareToIgnoreCase(street2);
        if (streetComp != 0) return streetComp;

        int num1 = extractHouseNumber(h1);
        int num2 = extractHouseNumber(h2);
        if (num1 != num2) return Integer.compare(num1, num2);

        return h1.compareToIgnoreCase(h2);
    }

    private static int extractHouseNumber(String address) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(\\d+)\\b").matcher(address);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (Exception ignored) {}
        }
        return 0;
    }

    private boolean containsVisitNumber(List<String> visits, String number) {
        for (String v : visits) {
            if (containsWholeHouseNumber(v.toLowerCase(Locale.ROOT), number)) return true;
        }
        return false;
    }

    private boolean containsWholeHouseNumber(String text, String word) {
        int pos = text.indexOf(word);
        while (pos >= 0) {
            if (isValidHouseNumber(text, word, pos)) return true;
            pos = text.indexOf(word, pos + 1);
        }
        return false;
    }

    private boolean isValidHouseNumber(String text, String word, int pos) {
        int end = pos + word.length();
        if (pos > 0 && text.charAt(pos - 1) == '.') return false;
        if (pos > 0 && Character.isDigit(text.charAt(pos - 1))) return false;
        if (end < text.length()) {
            char next = text.charAt(end);
            // A matching base house number also includes numbered buildings like 68.1/68.2.
            if (Character.isDigit(next)) return false;
            if (next == '.' && end + 1 < text.length()
                    && Character.isDigit(text.charAt(end + 1))) return true;
        }
        return true;
    }

    private void showError(String msg) {
        runOnUiThread(() -> {
            llLoadingContainer.setVisibility(View.GONE);
            etSearch.setEnabled(true);
            new AlertDialog.Builder(this)
                .setTitle("Загрузка")
                .setMessage(msg)
                .setPositiveButton("ОК", null)
                .show();
        });
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(progressUpdater);
        super.onDestroy();
        executor.shutdownNow();
    }
}
