package com.example.basehome;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

public class DeletedAddressesActivity extends AppCompatActivity {
    private DatabaseReference deletedReference;
    private DeletedAdapter adapter;
    private TextView emptyView;
    private ValueEventListener recordsListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_deleted_addresses);
        SwipeBackHelper.attach(this);
        findViewById(R.id.btnBackDeletedAddresses).setOnClickListener(v -> finish());
        emptyView = findViewById(R.id.tvDeletedAddressesEmpty);
        RecyclerView recycler = findViewById(R.id.rvDeletedAddresses);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DeletedAdapter(this::restoreRecord, this::confirmPermanentDelete, this::showRecordDetails);
        recycler.setAdapter(adapter);
        deletedReference = FirebaseDatabase.getInstance().getReference("deleted_addresses");
        verifyAdminAndLoad();
    }

    private void verifyAdminAndLoad() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            denyAccess();
            return;
        }
        FirebaseDatabase.getInstance().getReference("users").child(uid).child("isAdmin").get()
                .addOnSuccessListener(snapshot -> {
                    if (!Boolean.TRUE.equals(snapshot.getValue(Boolean.class))) {
                        denyAccess();
                        return;
                    }
                    recordsListener = new ValueEventListener() {
                        @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                            List<DeletedRecord> records = new ArrayList<>();
                            for (DataSnapshot child : snapshot.getChildren()) {
                                DeletedRecord record = DeletedRecord.from(child);
                                if (record != null) records.add(record);
                            }
                            records.sort((a, b) -> Long.compare(b.deletedAt, a.deletedAt));
                            resolveDeletedByNames(records);
                            adapter.submit(records);
                            emptyView.setVisibility(records.isEmpty() ? View.VISIBLE : View.GONE);
                        }
                        @Override public void onCancelled(@NonNull DatabaseError error) {
                            Toast.makeText(DeletedAddressesActivity.this, R.string.deleted_addresses_load_error, Toast.LENGTH_SHORT).show();
                        }
                    };
                    deletedReference.addValueEventListener(recordsListener);
                })
                .addOnFailureListener(error -> denyAccess());
    }

    private void resolveDeletedByNames(List<DeletedRecord> records) {
        boolean needsLookup = false;
        for (DeletedRecord record : records) {
            if (record.deletedByName == null || record.deletedByName.trim().isEmpty()) {
                needsLookup = true;
                break;
            }
        }
        if (!needsLookup) return;

        FirebaseDatabase.getInstance().getReference("users").get().addOnSuccessListener(users -> {
            for (DeletedRecord record : records) {
                if (record.deletedByName != null && !record.deletedByName.trim().isEmpty()) continue;
                DataSnapshot user = record.deletedBy == null ? null : users.child(record.deletedBy);
                String name = user == null ? null : user.child("name").getValue(String.class);
                if (name == null || name.trim().isEmpty()) {
                    name = user == null ? null : user.child("email").getValue(String.class);
                }
                record.deletedByName = name == null || name.trim().isEmpty()
                        ? (record.deletedBy == null ? "—" : record.deletedBy) : name.trim();
            }
            adapter.submit(records);
        });
    }

    private void showRecordDetails(DeletedRecord record) {
        ScrollView scrollView = new ScrollView(this);
        TextView details = new TextView(this);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        details.setPadding(padding, padding, padding, padding);
        details.setText(record.details);
        scrollView.addView(details);
        new AlertDialog.Builder(this)
                .setTitle(record.title)
                .setView(scrollView)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static void appendSnapshotDetails(DataSnapshot snapshot, StringBuilder result, int depth) {
        String key = snapshot.getKey();
        Object value = snapshot.getValue();
        if (value instanceof java.util.Map) {
            for (DataSnapshot child : snapshot.getChildren()) {
                appendSnapshotDetails(child, result, depth + 1);
            }
            return;
        }
        if (value instanceof java.util.List) {
            for (DataSnapshot child : snapshot.getChildren()) {
                appendSnapshotDetails(child, result, depth + 1);
            }
            return;
        }
        if (key == null || value == null) return;
        String label = detailLabel(key);
        for (int i = 0; i < Math.max(0, depth - 1); i++) result.append("    ");
        result.append(label).append(": ").append(value).append("\n");
    }

    private static String detailLabel(String key) {
        switch (key) {
            case "city": return "Город";
            case "street": return "Улица";
            case "house": return "Дом";
            case "centerName": return "Название организации";
            case "userName": return "Добавил";
            case "userId": return "UID создателя";
            case "tsh": return "ТШ";
            case "sid": return "SID";
            case "pdfUrl": return "PDF";
            case "number": return "Номер";
            case "intercomCode": return "Домофон";
            case "crossFloor": return "Этаж кросса";
            case "basementKey": return "Ключ от подвала";
            case "text": return "Текст";
            case "timestamp": return "Время";
            case "sockets": return "Розетки";
            case "reserves": return "Запасы";
            case "comments": return "Комментарии";
            case "entrances": return "Подъезды";
            default: return key;
        }
    }

    private void denyAccess() {
        Toast.makeText(this, R.string.deleted_addresses_admin_only, Toast.LENGTH_LONG).show();
        finish();
    }

    private void restoreRecord(DeletedRecord record) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            denyAccess();
            return;
        }
        FirebaseDatabase.getInstance().getReference("users").child(uid).child("isAdmin").get()
                .addOnSuccessListener(admin -> {
                    if (!Boolean.TRUE.equals(admin.getValue(Boolean.class))) {
                        denyAccess();
                        return;
                    }
                    AddressDeletionService.getInstance().restore(record.key, uid, (success, error) -> {
                        if (success) {
                            Toast.makeText(this, R.string.deleted_address_restored, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(this, getString(R.string.deleted_address_restore_failed,
                                    error == null ? "" : error.getLocalizedMessage()), Toast.LENGTH_LONG).show();
                        }
                    });
                });
    }

    private void confirmPermanentDelete(DeletedRecord record) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.deleted_address_permanent_title)
                .setMessage(R.string.deleted_address_permanent_confirm)
                .setPositiveButton(R.string.deleted_address_permanent_action, (dialog, which) -> {
                    String uid = FirebaseAuth.getInstance().getUid();
                    if (uid == null) {
                        denyAccess();
                        return;
                    }
                    AddressDeletionService.getInstance().permanentlyDelete(record.key, uid, (success, error) ->
                            Toast.makeText(this, success ? R.string.deleted_address_permanently_deleted : R.string.deleted_address_action_failed,
                                    Toast.LENGTH_LONG).show());
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override protected void onDestroy() {
        if (deletedReference != null && recordsListener != null) deletedReference.removeEventListener(recordsListener);
        super.onDestroy();
    }

    private static final class DeletedRecord {
        String key, sector, originalKey, deletedBy, deletedByName, title, details;
        long deletedAt;

        static DeletedRecord from(DataSnapshot snapshot) {
            String sector = snapshot.child("sector").getValue(String.class);
            String originalKey = snapshot.child("originalKey").getValue(String.class);
            if (sector == null || originalKey == null) return null;
            DeletedRecord record = new DeletedRecord();
            record.key = snapshot.getKey();
            record.sector = sector;
            record.originalKey = originalKey;
            record.deletedBy = snapshot.child("deletedBy").getValue(String.class);
            record.deletedByName = snapshot.child("deletedByName").getValue(String.class);
            Long timestamp = snapshot.child("deletedAt").getValue(Long.class);
            record.deletedAt = timestamp == null ? 0L : timestamp;
            DataSnapshot address = snapshot.child("address");
            String street = address.child("street").getValue(String.class);
            String house = address.child("house").getValue(String.class);
            String center = address.child("centerName").getValue(String.class);
            record.title = (AddressDeletionService.BUSINESS.equals(sector) ?
                    (center == null || center.trim().isEmpty() ? "" : center + " · ") : "") +
                    (street == null ? "" : street) + (house == null || house.isEmpty() ? "" : " " + house);
            if (record.title.trim().isEmpty()) record.title = originalKey;
            StringBuilder details = new StringBuilder();
            details.append("Сектор: ").append(AddressDeletionService.PHYSICAL.equals(sector)
                    ? "Жилой сектор" : "Бизнес сектор").append("\n");
            appendSnapshotDetails(address, details, 0);
            appendOptionalTree(snapshot.child("comments"), "Комментарии", details);
            appendOptionalTree(snapshot.child("entrances"), "Подъезды", details);
            if (AddressDeletionService.BUSINESS.equals(sector)) {
                appendOptionalTree(snapshot.child("sockets"), "Розетки", details);
                appendOptionalTree(snapshot.child("reserves"), "Запасы", details);
            }
            record.details = details.toString().trim();
            return record;
        }

        private static void appendOptionalTree(DataSnapshot tree, String title, StringBuilder result) {
            if (!tree.exists()) return;
            result.append("\n").append(title).append(":\n");
            appendSnapshotDetails(tree, result, 1);
        }
    }

    private static final class DeletedAdapter extends RecyclerView.Adapter<DeletedAdapter.Holder> {
        interface Action { void run(DeletedRecord record); }
        private final List<DeletedRecord> records = new ArrayList<>();
        private final Action restoreAction, deleteAction, detailsAction;
        DeletedAdapter(Action restoreAction, Action deleteAction, Action detailsAction) {
            this.restoreAction = restoreAction;
            this.deleteAction = deleteAction;
            this.detailsAction = detailsAction;
        }
        void submit(List<DeletedRecord> items) {
            records.clear();
            records.addAll(items);
            notifyDataSetChanged();
        }
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_deleted_address, parent, false));
        }
        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            DeletedRecord record = records.get(position);
            holder.title.setText(record.title);
            holder.sector.setText(AddressDeletionService.PHYSICAL.equals(record.sector) ? R.string.deleted_sector_physical : R.string.deleted_sector_business);
            String deletedBy = record.deletedByName == null || record.deletedByName.trim().isEmpty()
                    ? (record.deletedBy == null ? "—" : record.deletedBy) : record.deletedByName;
            holder.meta.setText(holder.itemView.getContext().getString(R.string.deleted_address_meta,
                    DateFormat.format("yyyy-MM-dd HH:mm", record.deletedAt), deletedBy));
            holder.itemView.setOnClickListener(v -> detailsAction.run(record));
            holder.restore.setOnClickListener(v -> restoreAction.run(record));
            holder.delete.setOnClickListener(v -> deleteAction.run(record));
        }
        @Override public int getItemCount() { return records.size(); }
        static final class Holder extends RecyclerView.ViewHolder {
            final TextView title, sector, meta;
            final Button restore, delete;
            Holder(View view) {
                super(view);
                title = view.findViewById(R.id.tvDeletedAddressTitle);
                sector = view.findViewById(R.id.tvDeletedAddressSector);
                meta = view.findViewById(R.id.tvDeletedAddressMeta);
                restore = view.findViewById(R.id.btnRestoreDeletedAddress);
                delete = view.findViewById(R.id.btnPermanentDeleteAddress);
            }
        }
    }
}
