package com.microtec.tvlauncher.data

import android.content.Context
import androidx.room.*

@Entity(tableName = "categories", indices = [Index(value = ["systemKey"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
    val hidden: Boolean = false,
    val systemKey: String? = null
)

/** categoryId = -1 is the global hidden-apps bucket. */
@Entity(tableName = "placements", primaryKeys = ["packageName", "categoryId"])
data class PlacementEntity(
    val packageName: String,
    val categoryId: Long,
    val sortOrder: Int,
    val hidden: Boolean = false
)

@Dao
interface LauncherDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun categories(): List<CategoryEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertCategory(c: CategoryEntity): Long
    @Update fun updateCategory(c: CategoryEntity)
    @Delete fun deleteCategory(c: CategoryEntity)
    @Query("DELETE FROM placements WHERE categoryId = :categoryId")
    fun deletePlacementsForCategory(categoryId: Long)

    @Query("SELECT * FROM placements ORDER BY categoryId ASC, sortOrder ASC")
    fun placements(): List<PlacementEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertPlacement(p: PlacementEntity)
    @Query("DELETE FROM placements WHERE packageName = :pkg AND categoryId = :categoryId")
    fun deletePlacement(pkg: String, categoryId: Long)
    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM placements WHERE categoryId = :categoryId")
    fun maxPlacementOrder(categoryId: Long): Int
}

@Database(entities = [CategoryEntity::class, PlacementEntity::class], version = 1, exportSchema = false)
abstract class LauncherDb : RoomDatabase() {
    abstract fun dao(): LauncherDao
    companion object {
        @Volatile private var instance: LauncherDb? = null
        fun get(context: Context): LauncherDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, LauncherDb::class.java, "launcher.db")
                .fallbackToDestructiveMigration().build().also { instance = it }
        }
        /** Call from a background thread. Seeds Projectivy-style system rows once. */
        fun seedIfNeeded(context: Context) {
            val dao = get(context).dao()
            if (dao.categories().isEmpty()) {
                dao.insertCategory(CategoryEntity(id = 1, name = "Favorites", sortOrder = 0, systemKey = "favorites"))
                dao.insertCategory(CategoryEntity(id = 2, name = "All Apps", sortOrder = 1, systemKey = "all"))
                dao.insertCategory(CategoryEntity(id = 3, name = "Inputs", sortOrder = 2, systemKey = "inputs"))
            }
        }
    }
}
