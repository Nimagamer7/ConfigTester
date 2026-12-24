package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY lastUpdatedAt DESC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): SubscriptionEntity?

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SubscriptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SubscriptionEntity): Long

    @Update
    suspend fun update(entity: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM subscriptions")
    suspend fun deleteAll()
}

@Dao
interface ConfigNodeDao {
    @Query("SELECT * FROM config_nodes ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ConfigNodeEntity>>

    @Query("SELECT * FROM config_nodes")
    suspend fun getAll(): List<ConfigNodeEntity>

    @Query("SELECT * FROM config_nodes WHERE subscriptionId = :subscriptionId")
    suspend fun getBySubscription(subscriptionId: Long): List<ConfigNodeEntity>

    @Query("SELECT * FROM config_nodes WHERE rawUri = :rawUri LIMIT 1")
    suspend fun getByRawUri(rawUri: String): ConfigNodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConfigNodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<ConfigNodeEntity>): List<Long>

    @Update
    suspend fun update(entity: ConfigNodeEntity)

    @Query("DELETE FROM config_nodes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM config_nodes WHERE subscriptionId = :subscriptionId")
    suspend fun deleteBySubscription(subscriptionId: Long)

    @Query("DELETE FROM config_nodes")
    suspend fun deleteAll()
}
