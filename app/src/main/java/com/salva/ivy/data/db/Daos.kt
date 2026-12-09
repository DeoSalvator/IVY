package com.salva.ivy.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkAlertDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(alert: WorkAlertEntity): Long

    @Query("SELECT * FROM work_alerts WHERE dedupeKey = :dedupeKey LIMIT 1")
    suspend fun findByDedupeKey(dedupeKey: String): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<WorkAlertEntity>>

    @Query("SELECT * FROM work_alerts ORDER BY timestampMillis DESC LIMIT 1")
    fun observeLatest(): Flow<WorkAlertEntity?>

    @Query("SELECT * FROM work_alerts WHERE id = :id")
    suspend fun getById(id: Long): WorkAlertEntity?

    @Update
    suspend fun update(alert: WorkAlertEntity)

    @Query("UPDATE work_alerts SET acknowledged = 1, acknowledgedAtMillis = :atMillis WHERE id = :id")
    suspend fun acknowledge(id: Long, atMillis: Long)

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latestFrom(address: String, since: Long): WorkAlertEntity?

    @Query("SELECT * FROM work_alerts WHERE senderAddress = :address AND type = :type AND timestampMillis >= :since ORDER BY timestampMillis DESC LIMIT 1")
    suspend fun latestOfTypeFrom(address: String, type: com.salva.ivy.classifier.WorkType, since: Long): WorkAlertEntity?

    @Query("SELECT acknowledged FROM work_alerts WHERE id = :id")
    suspend fun isAcknowledged(id: Long): Boolean?
}

@Dao
interface SenderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(sender: SenderEntity)

    @Query("SELECT * FROM senders WHERE address = :address")
    suspend fun get(address: String): SenderEntity?

    @Query("SELECT * FROM senders ORDER BY workMessageCount DESC")
    fun observeAll(): Flow<List<SenderEntity>>

    @Query("UPDATE senders SET classification = :classification WHERE address = :address")
    suspend fun setClassification(address: String, classification: com.salva.ivy.classifier.SenderClassification)

    @Query(
        "UPDATE senders SET totalMessageCount = totalMessageCount + 1, " +
            "workMessageCount = workMessageCount + :workIncrement WHERE address = :address"
    )
    suspend fun recordMessage(address: String, workIncrement: Int)
}

@Dao
interface FeedbackDao {
    @Insert
    suspend fun insert(feedback: FeedbackEntity)

    @Query("SELECT * FROM feedback ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<FeedbackEntity>>
}
