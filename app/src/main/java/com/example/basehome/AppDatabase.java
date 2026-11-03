package com.example.basehome;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {GoogleAddressEntity.class}, version = 5, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE INDEX IF NOT EXISTS index_google_addresses_city_streetHouseKey "
                    + "ON google_addresses (city, streetHouseKey)");
        }
    };

    private static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("UPDATE google_addresses SET streetHouseKey = "
                    + "REPLACE(REPLACE(REPLACE(streetHouseKey, 'Ё', 'е'), 'ё', 'е'), 'Е', 'е')");
            database.execSQL("UPDATE google_addresses SET city = "
                    + "REPLACE(REPLACE(REPLACE(city, 'Ё', 'Е'), 'ё', 'е'), 'Е', 'Е')");
        }
    };

    public abstract GoogleAddressDao googleAddressDao();

    private static volatile AppDatabase INSTANCE;

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, "basehome_db")
                            .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
